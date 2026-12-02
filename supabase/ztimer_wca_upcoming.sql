-- ZTimer: upcoming WCA competitions per competitor.
-- Run this in Supabase  (Dashboard -> SQL Editor -> New query -> paste -> Run).  It is safe to run again.
--
-- How it works
--  * A scheduled GitHub job (.github/workflows/wca-upcoming-sync.yml) reads every upcoming competition from the
--    WCA, reads each competition's public registration list (WCIF) and stores "this WCA ID is registered for
--    that competition, for these events" here.
--  * The app and the website only call zt_wca_upcoming(wca_id). Nobody can read the tables directly
--    (row level security is on, there are no policies), exactly like the sync tables.
--  * The writing functions can only be called with the service-role key, which only lives in a GitHub secret.

create table if not exists public.zt_wca_comps (
  id            text primary key,              -- WCA competition id, e.g. MetroTownSpeedcubingOpen2026
  name          text not null,
  city          text,
  country_iso2  text,
  start_date    date not null,
  end_date      date not null,
  synced_at     timestamptz not null default now()   -- when the registrations of this competition were last read
);

create table if not exists public.zt_wca_regs (
  wca_id          text not null,               -- e.g. 2023CUAR02
  competition_id  text not null references public.zt_wca_comps(id) on delete cascade,
  event_ids       text[] not null default '{}',  -- the events they registered for, e.g. {333,222,pyram}
  primary key (wca_id, competition_id)
);
create index if not exists zt_wca_regs_comp on public.zt_wca_regs (competition_id);
create index if not exists zt_wca_comps_end on public.zt_wca_comps (end_date);

create table if not exists public.zt_wca_sync_state (
  id        int primary key default 1 check (id = 1),
  last_run  timestamptz
);
insert into public.zt_wca_sync_state (id, last_run) values (1, null) on conflict do nothing;

alter table public.zt_wca_comps      enable row level security;
alter table public.zt_wca_regs       enable row level security;
alter table public.zt_wca_sync_state enable row level security;
revoke all on public.zt_wca_comps, public.zt_wca_regs, public.zt_wca_sync_state from anon, authenticated;

-- What the app and the website ask: the upcoming competitions a competitor is registered for.
create or replace function public.zt_wca_upcoming(p_wca_id text)
returns jsonb language sql stable security definer set search_path = public as $$
  select jsonb_build_object(
    'synced_at', (select last_run from public.zt_wca_sync_state where id = 1),
    'known', (select count(*) from public.zt_wca_comps),
    'comps', coalesce((
      select jsonb_agg(jsonb_build_object(
               'id', c.id, 'name', c.name, 'city', c.city, 'country_iso2', c.country_iso2,
               'start_date', c.start_date, 'end_date', c.end_date, 'event_ids', r.event_ids)
             order by c.start_date, c.id)
        from public.zt_wca_regs r
        join public.zt_wca_comps c on c.id = r.competition_id
       where r.wca_id = upper(btrim(p_wca_id)) and c.end_date >= current_date
    ), '[]'::jsonb)
  );
$$;
revoke all on function public.zt_wca_upcoming(text) from public;
grant execute on function public.zt_wca_upcoming(text) to anon, authenticated;

-- Used by the sync job: stores one competition. p_regs = [{"wca_id": "...", "event_ids": ["333", ...]}, ...]
-- When p_regs is null only the competition's own details are updated and its registrations are left alone.
-- Replacing the registrations of a competition happens in one step, so nobody sees half a list.
create or replace function public.zt_wca_ingest(p_comp jsonb, p_regs jsonb)
returns void language plpgsql security definer set search_path = public as $$
begin
  insert into public.zt_wca_comps (id, name, city, country_iso2, start_date, end_date, synced_at)
  values (p_comp->>'id', coalesce(p_comp->>'name', p_comp->>'id'), p_comp->>'city', p_comp->>'country_iso2',
          (p_comp->>'start_date')::date, coalesce((p_comp->>'end_date')::date, (p_comp->>'start_date')::date), now())
  on conflict (id) do update
     set name = excluded.name, city = excluded.city, country_iso2 = excluded.country_iso2,
         start_date = excluded.start_date, end_date = excluded.end_date,
         synced_at = case when p_regs is null then public.zt_wca_comps.synced_at else now() end;
  if p_regs is not null then
    delete from public.zt_wca_regs where competition_id = p_comp->>'id';
    insert into public.zt_wca_regs (wca_id, competition_id, event_ids)
    select upper(x->>'wca_id'), p_comp->>'id',
           coalesce(array(select jsonb_array_elements_text(x->'event_ids')), '{}')
      from jsonb_array_elements(p_regs) x
     where coalesce(x->>'wca_id', '') <> ''
    on conflict (wca_id, competition_id) do update set event_ids = excluded.event_ids;
  end if;
end;
$$;
revoke all on function public.zt_wca_ingest(jsonb, jsonb) from public, anon, authenticated;
grant execute on function public.zt_wca_ingest(jsonb, jsonb) to service_role;

-- Used by the sync job at the end of a run: forgets competitions that are over, or that the WCA no longer lists
-- (cancelled, hidden). p_keep is the list of every competition id the WCA listed this run. An empty list only
-- removes finished competitions, so a WCA outage can never wipe the table.
create or replace function public.zt_wca_prune(p_keep jsonb)
returns int language plpgsql security definer set search_path = public as $$
declare n int;
begin
  delete from public.zt_wca_comps
   where end_date < current_date - 1
      or (jsonb_array_length(coalesce(p_keep, '[]'::jsonb)) > 0
          and id not in (select jsonb_array_elements_text(p_keep)));
  get diagnostics n = row_count;
  update public.zt_wca_sync_state set last_run = now() where id = 1;
  return n;
end;
$$;
revoke all on function public.zt_wca_prune(jsonb) from public, anon, authenticated;
grant execute on function public.zt_wca_prune(jsonb) to service_role;
