/* ZTimer: background sync of "who is registered for which upcoming WCA competition".
   Run by .github/workflows/wca-upcoming-sync.yml (Node 20+, no packages needed). Copyright (C) 2026 Zel (ZelCubes), GPL-3.0.

   1. Lists every upcoming competition from the WCA API:  GET /api/v0/competitions?start=YYYY-MM-DD  (all pages).
   2. For each one reads the public WCIF:                GET /api/v0/competitions/{id}/wcif/public  (no login needed).
   3. Keeps the persons that have a wcaId and registration.status === "accepted" (and are competing).
   4. Stores competition details + each competitor's registered events in Supabase (zt_wca_ingest).

   Being gentle with the WCA: a pause between requests, retries that obey Retry-After, and an age-based refresh so far-away
   competitions are only re-read now and then. (ETag / If-None-Match is NOT used for the registration lists on purpose: the
   WCA does not change a competition's ETag when somebody registers, so a "304 Not Modified" could hide new registrations.) */

const WCA = process.env.WCA_API || 'https://www.worldcubeassociation.org/api/v0';
const SB_URL = (process.env.SUPABASE_URL || '').replace(/\/+$/, '');
const SB_KEY = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
const DELAY_MS = +(process.env.WCA_DELAY_MS || 400);          // pause between WCA requests
const PER_PAGE = 100;
const FORCE = process.env.FORCE_FULL === '1' || process.env.FORCE_FULL === 'true';
const UA = 'ZTimer-sync (+https://github.com/zelcubecodes/ZTimer)';

if (!SB_URL || !SB_KEY) { console.error('Set SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY (GitHub: Settings -> Secrets and variables -> Actions).'); process.exit(1); }

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const today = () => new Date().toISOString().slice(0, 10);

/* GET with retries: 429 waits for Retry-After, 5xx and network errors back off. Returns {status, json, headers}. */
async function wcaGet(url) {
  let wait = 2000;
  for (let attempt = 1; attempt <= 5; attempt++) {
    try {
      const res = await fetch(url, { headers: { Accept: 'application/json', 'User-Agent': UA } });
      if (res.status === 429) {
        const ra = +res.headers.get('retry-after') || 30;
        console.log(`  rate limited, waiting ${ra}s`); await sleep(ra * 1000 + 500); continue;
      }
      if (res.status >= 500) throw new Error('HTTP ' + res.status);
      if (res.status === 404 || res.status === 403) return { status: res.status, json: null, headers: res.headers };
      if (!res.ok) throw new Error('HTTP ' + res.status);
      return { status: res.status, json: await res.json(), headers: res.headers };
    } catch (e) {
      if (attempt === 5) throw e;
      console.log(`  ${e.message}, retry ${attempt} in ${wait / 1000}s`); await sleep(wait); wait *= 2;
    }
  }
}

async function sb(path, opts = {}) {
  const res = await fetch(SB_URL + path, { ...opts, headers: { apikey: SB_KEY, Authorization: 'Bearer ' + SB_KEY, 'Content-Type': 'application/json', ...(opts.headers || {}) } });
  if (!res.ok) throw new Error(`Supabase ${path} -> HTTP ${res.status}: ${(await res.text()).slice(0, 300)}`);
  const t = await res.text();
  return t ? JSON.parse(t) : null;
}

/* step 1: every upcoming competition, page by page */
async function listUpcoming() {
  const out = new Map();
  for (let page = 1; page <= 200; page++) {
    const r = await wcaGet(`${WCA}/competitions?start=${today()}&sort=start_date&per_page=${PER_PAGE}&page=${page}`);
    const arr = Array.isArray(r.json) ? r.json : [];
    arr.forEach((c) => { if (c && c.id && !out.has(c.id)) out.set(c.id, c); });
    console.log(`list page ${page}: ${arr.length} competitions (${out.size} so far)`);
    if (arr.length < PER_PAGE) break;
    await sleep(DELAY_MS);
  }
  return [...out.values()];
}

/* how old the stored registrations may get before this run reads them again: soon = often, far away = rarely */
function maxAgeHours(startDate) {
  const days = (Date.parse(startDate + 'T00:00:00Z') - Date.now()) / 864e5;
  return days <= 14 ? 0 : days <= 60 ? 6 : 20;
}

async function storedComps() {
  const rows = new Map();
  for (let off = 0; ; off += 1000) {
    const part = await sb(`/rest/v1/zt_wca_comps?select=id,name,city,country_iso2,start_date,end_date,synced_at&order=id&limit=1000&offset=${off}`);
    part.forEach((r) => rows.set(r.id, r));
    if (part.length < 1000) break;
  }
  return rows;
}

const meta = (c) => ({ id: c.id, name: c.name, city: c.city || '', country_iso2: c.country_iso2 || '', start_date: c.start_date, end_date: c.end_date || c.start_date });

async function main() {
  const t0 = Date.now();
  const comps = await listUpcoming();
  if (!comps.length) throw new Error('The WCA returned no upcoming competitions, nothing was changed.');
  const stored = await storedComps();
  let read = 0, skipped = 0, failed = 0, regsTotal = 0;

  for (const c of comps) {
    const old = stored.get(c.id);
    const ageH = old ? (Date.now() - Date.parse(old.synced_at)) / 36e5 : Infinity;
    if (!FORCE && old && ageH < maxAgeHours(c.start_date)) {
      /* registrations are fresh enough; only refresh the competition's own details if they changed */
      const m = meta(c);
      if (old.name !== m.name || (old.city || '') !== m.city || (old.country_iso2 || '') !== m.country_iso2 || old.start_date !== m.start_date || old.end_date !== m.end_date) {
        await sb('/rest/v1/rpc/zt_wca_ingest', { method: 'POST', body: JSON.stringify({ p_comp: m, p_regs: null }) });
      }
      skipped++; continue;
    }
    try {
      const r = await wcaGet(`${WCA}/competitions/${encodeURIComponent(c.id)}/wcif/public`);
      if (!r.json) { console.log(`${c.id}: HTTP ${r.status}, skipped`); skipped++; await sleep(DELAY_MS); continue; }
      /* step 3: persons with a WCA ID whose registration is accepted */
      const regs = (r.json.persons || [])
        .filter((p) => p && p.wcaId && p.registration && p.registration.status === 'accepted' && p.registration.isCompeting !== false)
        .map((p) => ({ wca_id: String(p.wcaId).toUpperCase(), event_ids: p.registration.eventIds || [] }));
      /* step 4: replace this competition's registrations in one go */
      await sb('/rest/v1/rpc/zt_wca_ingest', { method: 'POST', body: JSON.stringify({ p_comp: meta(c), p_regs: regs }) });
      read++; regsTotal += regs.length;
      console.log(`${c.id}: ${regs.length} registered`);
    } catch (e) {
      failed++; console.log(`${c.id}: failed (${e.message})`);
    }
    await sleep(DELAY_MS);
  }

  /* forget finished / unlisted competitions. If many reads failed, do not prune: better stale than empty. */
  let pruned = 0;
  if (failed <= comps.length / 2) pruned = await sb('/rest/v1/rpc/zt_wca_prune', { method: 'POST', body: JSON.stringify({ p_keep: comps.map((c) => c.id) }) });
  console.log(`Done in ${Math.round((Date.now() - t0) / 1000)}s: ${comps.length} upcoming, ${read} read (${regsTotal} registrations), ${skipped} fresh/skipped, ${failed} failed, ${pruned} removed.`);
  if (failed > comps.length / 2) process.exit(1);
}

main().catch((e) => { console.error(e); process.exit(1); });
