-- ZTimer sync (v5): run this in Supabase  (Dashboard -> SQL Editor -> New query -> paste -> Run).
-- It is safe to run again on top of the old version: it keeps all your data and only replaces the function.
--
-- How it works
--  * Nobody can read the tables directly (row level security is on and there are no policies).
--  * The app and the website only call the function zt_sync(), giving their secret sync code.
--    The code is never stored: only its SHA-256 hash is.
--  * One call both uploads what changed on that device and downloads what changed elsewhere.
--  * Each person also has an optional unique nickname (for friends / racing later).
--
-- What is better than v1
--  * No more "Server answered 500": the same solve twice in one upload, decimal numbers and
--    bad rows no longer crash the function. Anything unexpected comes back as a readable error.
--  * Downloading in pages never skips solves any more (every row gets its own unique timestamp).
--  * An upload is limited to 2000 solves per call and text fields are trimmed to a sane length.
--  * The server now refuses duplicates: the same solve (same puzzle, category, second, time and scramble) saved
--    under two different ids is kept once. The extra copy is turned into a deletion that every device picks up,
--    so duplicates also disappear from the app and the website by themselves.
--  * Deleted solves are first kept as small "deleted" markers so every device learns about the deletion. The server
--    removes those markers for good once they are 60 days old.
--  * A deleted solve can no longer come back. If a device that had not synced yet still held the solve and uploaded it
--    again, the server used to turn the deletion back into a normal solve. Now the deletion wins and that device
--    removes its copy on the spot.
--  * New zt_settings(): the app and the website keep their settings (theme, colours, ...) in sync through it.
--  * New zt_poll(): a tiny question ("did anything change?") the app and website ask every few seconds,
--    so a solve shows up on the other device almost live without downloading everything each time.

create extension if not exists pgcrypto with schema extensions;

create table if not exists public.zt_users (
  id          uuid primary key default gen_random_uuid(),
  code_hash   text not null unique,
  nick        text,
  created_at  timestamptz not null default now()
);
alter table public.zt_users add column if not exists settings jsonb;
alter table public.zt_users add column if not exists settings_at bigint not null default 0;
create unique index if not exists zt_users_nick_ci on public.zt_users (lower(nick)) where nick is not null;

create table if not exists public.zt_solves (
  user_id     uuid not null references public.zt_users(id) on delete cascade,
  uid         text not null,              -- stable id made by the device that recorded the solve
  puzzle      text not null,              -- the app's puzzle type, e.g. 333, 222, pyra, mega, 333oh
  category    text not null default 'Normal',
  time_ms     bigint not null,
  penalty     int  not null default 0,    -- the app's penalty: 0 none, 1 +2, 2 DNF
  solved_at   bigint not null,            -- milliseconds since 1970
  scramble    text,
  comment     text,
  history     boolean not null default false,
  deleted     boolean not null default false,
  updated_at  timestamptz not null default now(),
  primary key (user_id, uid)
);
create index if not exists zt_solves_pull on public.zt_solves (user_id, updated_at);
create index if not exists zt_solves_old_deleted on public.zt_solves (updated_at) where deleted;
-- makes the duplicate check fast: same user, same second, same time
create index if not exists zt_solves_same on public.zt_solves (user_id, (solved_at / 1000), time_ms) where not deleted;

alter table public.zt_users  enable row level security;
alter table public.zt_solves enable row level security;
revoke all on public.zt_users, public.zt_solves from anon, authenticated;

-- One-time tidy-up of solves saved by the old version: they were stamped with identical timestamps in
-- big uploads, which could make a very large download skip some of them. Gives each its own timestamp.
update public.zt_solves s
   set updated_at = s.updated_at + r.k * interval '1 microsecond'
  from (select user_id, uid, row_number() over (partition by user_id, updated_at order by uid) - 1 as k
          from public.zt_solves) r
 where s.user_id = r.user_id and s.uid = r.uid and r.k > 0;

-- A tiny helper: turns anything the clients send into a whole number, or a default, and never raises an error.
create or replace function public.zt_num(p text, p_default bigint default 0)
returns bigint language plpgsql immutable as $$
begin
  if p is null or btrim(p) = '' then return p_default; end if;
  return round(p::numeric)::bigint;
exception when others then
  return p_default;
end;
$$;

-- p_code   secret sync code (at least 16 characters)
-- p_nick   nickname to claim or change; null or '' leaves it alone
-- p_since  server_time returned by the previous call (null the first time)
-- p_solves array of solves that are new or changed on this device (deleted:true marks a deletion)
create or replace function public.zt_sync(p_code text, p_nick text, p_since timestamptz, p_solves jsonb)
returns jsonb
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  v_hash  text;
  v_user  uuid;
  v_nick  text;
  v_now   timestamptz := clock_timestamp();
  v_last  timestamptz;               -- the newest timestamp this call wrote
  v_rows  jsonb;
  v_more  boolean := false;
  v_limit int := 2000;
  v_max   int := 2000;               -- most solves accepted in one upload
begin
  if p_code is null or length(p_code) < 16 or length(p_code) > 128 then
    return jsonb_build_object('error', 'bad_code');
  end if;
  v_hash := encode(digest(p_code, 'sha256'), 'hex');

  select id, nick into v_user, v_nick from zt_users where code_hash = v_hash;
  if v_user is null then
    insert into zt_users (code_hash) values (v_hash)
    on conflict (code_hash) do nothing;
    select id, nick into v_user, v_nick from zt_users where code_hash = v_hash;
  end if;

  if p_nick is not null and btrim(p_nick) <> '' then
    if btrim(p_nick) !~ '^[A-Za-z0-9_]{3,20}$' then
      return jsonb_build_object('error', 'bad_nick');
    end if;
    if lower(btrim(p_nick)) is distinct from lower(coalesce(v_nick, '')) then
      if exists (select 1 from zt_users where lower(nick) = lower(btrim(p_nick)) and id <> v_user) then
        return jsonb_build_object('error', 'nick_taken');
      end if;
    end if;
    update zt_users set nick = btrim(p_nick) where id = v_user returning nick into v_nick;
  end if;

  v_last := v_now;

  -- deleted markers every device has had two months to pick up are removed for good
  delete from zt_solves where user_id = v_user and deleted and updated_at < v_now - interval '60 days';

  -- upload
  if p_solves is not null and jsonb_typeof(p_solves) = 'array' and jsonb_array_length(p_solves) > 0 then
    if jsonb_array_length(p_solves) > v_max then
      return jsonb_build_object('error', 'too_many');
    end if;

    -- 1. one row per uid (if a device sends the same solve twice, the last copy wins)
    -- 2. a solve that is the same as a live one saved under another id is stored as a deletion instead
    -- 3. every row gets its own timestamp, one microsecond apart, so paging can never split a tie
    with src as (
      select distinct on (s->>'uid')
             s->>'uid' as uid, s, n
      from jsonb_array_elements(p_solves) with ordinality t(s, n)
      where jsonb_typeof(s) = 'object' and nullif(btrim(s->>'uid'), '') is not null and length(s->>'uid') <= 200
      order by s->>'uid', n desc
    ), prep as (
      select uid, row_number() over (order by n) as k,
             left(coalesce(nullif(s->>'puzzle', ''), 'other'), 40)       as puzzle,
             left(coalesce(nullif(s->>'category', ''), 'Normal'), 100)   as category,
             greatest(zt_num(s->>'time'), 0)                             as time_ms,
             least(greatest(zt_num(s->>'penalty'), 0), 2)::int           as penalty,
             greatest(zt_num(s->>'date'), 0)                             as solved_at,
             left(s->>'scramble', 2000)                                  as scramble,
             left(s->>'comment', 2000)                                   as comment,
             coalesce(s->>'history' in ('true', 't', '1'), false)        as history,
             coalesce(s->>'deleted' in ('true', 't', '1'), false)        as del
      from src
    ), flagged as (
      select p.*,
        ( not p.del and p.solved_at > 0 and length(coalesce(p.scramble, '')) >= 5
          and not exists (select 1 from zt_solves z where z.user_id = v_user and z.uid = p.uid)
          and ( exists (select 1 from zt_solves z
                         where z.user_id = v_user and not z.deleted and z.uid <> p.uid
                           and z.puzzle = p.puzzle and z.category = p.category
                           and z.solved_at / 1000 = p.solved_at / 1000
                           and z.time_ms = p.time_ms and z.scramble = p.scramble)
             or exists (select 1 from prep q
                         where q.k < p.k and not q.del and q.uid <> p.uid
                           and q.puzzle = p.puzzle and q.category = p.category
                           and q.solved_at / 1000 = p.solved_at / 1000
                           and q.time_ms = p.time_ms and q.scramble = p.scramble) )
        ) as dup,
        -- A device that has not heard about a deletion yet (its last sync is older than the deletion) must not bring
        -- the solve back to life. The deletion stays, and it is stamped just before this call so that device gets it
        -- right away and removes its copy. A device that already knows about the deletion (for example because you
        -- imported a backup on purpose) is not blocked.
        ( not p.del
          and exists (select 1 from zt_solves z
                       where z.user_id = v_user and z.uid = p.uid and z.deleted
                         and (p_since is null or z.updated_at > p_since))
        ) as zombie
      from prep p
    ), ins as (
      insert into zt_solves (user_id, uid, puzzle, category, time_ms, penalty, solved_at, scramble, comment, history, deleted, updated_at)
      select v_user, uid, puzzle, category, time_ms, penalty, solved_at, scramble, comment, history,
             (del or dup or zombie),
             -- a duplicate (or a stale copy of a deleted solve) is stamped just BEFORE this call, so the device that sent it gets the deletion back right away
             case when dup or zombie then v_now - k * interval '1 microsecond' else v_now + k * interval '1 microsecond' end
      from flagged
      on conflict (user_id, uid) do update set
        -- a deletion only flips the flag, the rest of the row stays so every device can find the solve it refers to
        puzzle     = case when excluded.deleted then zt_solves.puzzle     else excluded.puzzle     end,
        category   = case when excluded.deleted then zt_solves.category   else excluded.category   end,
        time_ms    = case when excluded.deleted then zt_solves.time_ms    else excluded.time_ms    end,
        penalty    = case when excluded.deleted then zt_solves.penalty    else excluded.penalty    end,
        solved_at  = case when excluded.deleted then zt_solves.solved_at  else excluded.solved_at  end,
        scramble   = case when excluded.deleted then zt_solves.scramble   else excluded.scramble   end,
        comment    = case when excluded.deleted then zt_solves.comment    else excluded.comment    end,
        history    = case when excluded.deleted then zt_solves.history    else excluded.history    end,
        deleted    = excluded.deleted,
        updated_at = excluded.updated_at
      returning updated_at
    )
    select coalesce(max(updated_at), v_now) into v_last from ins;
  end if;

  -- download: everything that changed since the last call, except what this call just uploaded
  select coalesce(jsonb_agg(to_jsonb(r) order by r.updated_at), '[]'::jsonb) into v_rows from (
    select uid, puzzle, category, time_ms as time, penalty, solved_at as date, scramble, comment, history, deleted, updated_at
    from zt_solves
    where user_id = v_user and updated_at <= v_now and (p_since is null or updated_at > p_since)
    order by updated_at
    limit v_limit + 1
  ) r;

  if jsonb_array_length(v_rows) > v_limit then
    v_more := true;
    v_rows := (select jsonb_agg(e order by n) from jsonb_array_elements(v_rows) with ordinality t(e, n) where n <= v_limit);
  end if;

  return jsonb_build_object(
    'ok', true, 'nick', v_nick, 'solves', v_rows, 'more', v_more,
    -- when there is more to download the next call continues after the last row sent,
    -- otherwise it continues after everything this call wrote (so a device never gets its own upload back)
    'server_time', to_char((case when v_more then (v_rows->(v_limit - 1)->>'updated_at')::timestamptz else v_last end) at time zone 'utc',
                           'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'));
exception when others then
  -- never let the app see a bare "500": say what went wrong
  return jsonb_build_object('error', 'server', 'detail', left(sqlerrm, 200), 'code', sqlstate);
end;
$$;

revoke all on function public.zt_sync(text, text, timestamptz, jsonb) from public;
grant execute on function public.zt_sync(text, text, timestamptz, jsonb) to anon, authenticated;

-- One-time cleanup of duplicates that already exist: the same solve (puzzle, category, second, time, scramble)
-- saved twice or more. One copy stays, the others become deletions, and the copy that stays is touched so every
-- device downloads it again (a device that happened to hold the deleted copy gets the good one back).
do $$
declare v_t timestamptz := clock_timestamp();
begin
  create temp table zt_dupes on commit drop as
    select user_id, uid, keep,
           row_number() over (order by user_id, uid) as n
    from (
      select user_id, uid,
             row_number()  over w as rn,
             first_value(uid) over w as keep
      from public.zt_solves
      where not deleted and solved_at > 0 and length(coalesce(scramble, '')) >= 5
      window w as (partition by user_id, puzzle, category, solved_at / 1000, time_ms, scramble order by updated_at, uid)
    ) x
    where rn > 1;

  update public.zt_solves s
     set deleted = true, updated_at = v_t + d.n * interval '1 microsecond'
    from zt_dupes d
   where s.user_id = d.user_id and s.uid = d.uid;

  update public.zt_solves s
     set updated_at = v_t + interval '1 second' + k.n * interval '1 microsecond'
    from (select user_id, keep, row_number() over (order by user_id, keep) as n
            from (select distinct user_id, keep from zt_dupes) y) k
   where s.user_id = k.user_id and s.uid = k.keep;
end $$;

-- The "did anything change?" question: new solves or deletions since p_since, or settings changed since p_settings_at.
-- It writes nothing and does not create users.
drop function if exists public.zt_poll(text, timestamptz);
create or replace function public.zt_poll(p_code text, p_since timestamptz, p_settings_at bigint default 0)
returns jsonb
language plpgsql
security definer
set search_path = public, extensions
as $$
declare v_user uuid; v_set_at bigint;
begin
  if p_code is null or length(p_code) < 16 or length(p_code) > 128 then
    return jsonb_build_object('ok', true, 'changed', false);
  end if;
  select id, settings_at into v_user, v_set_at from zt_users where code_hash = encode(digest(p_code, 'sha256'), 'hex');
  if v_user is null then
    return jsonb_build_object('ok', true, 'changed', false);
  end if;
  return jsonb_build_object('ok', true, 'changed',
    p_since is null
    or coalesce(v_set_at, 0) > coalesce(p_settings_at, 0)
    or exists (select 1 from zt_solves where user_id = v_user and updated_at > p_since));
exception when others then
  return jsonb_build_object('error', 'server', 'detail', left(sqlerrm, 200));
end;
$$;
revoke all on function public.zt_poll(text, timestamptz, bigint) from public;
grant execute on function public.zt_poll(text, timestamptz, bigint) to anon, authenticated;

-- Settings that mean the same on the app and the website (theme, colours, timer options...).
-- p_settings: an object like {"theme": {"v": "Pixie Falls", "t": 1700000000000}, ...}. "t" is when that one setting was
-- changed on the device (milliseconds since 1970). Each setting is decided on its own: the newest change wins, so changing
-- the theme on one device and the timer on another loses nothing. Send null to only read.
create or replace function public.zt_settings(p_code text, p_settings jsonb)
returns jsonb
language plpgsql
security definer
set search_path = public, extensions
as $$
declare v_user uuid; v_cur jsonb; k text; val jsonb; v_changed boolean := false;
begin
  if p_code is null or length(p_code) < 16 or length(p_code) > 128 then
    return jsonb_build_object('error', 'bad_code');
  end if;
  select id, coalesce(settings, '{}'::jsonb) into v_user, v_cur
    from zt_users where code_hash = encode(digest(p_code, 'sha256'), 'hex');
  if v_user is null then
    return jsonb_build_object('ok', true, 'settings', '{}'::jsonb, 'at', 0);
  end if;
  if p_settings is not null and jsonb_typeof(p_settings) = 'object' and length(p_settings::text) <= 20000 then
    for k, val in select key, value from jsonb_each(p_settings) loop
      if length(k) <= 40 and jsonb_typeof(val) = 'object' and val ? 'v'
         and ( v_cur -> k is null
               or coalesce(zt_num(val ->> 't'), 0) > coalesce(zt_num(v_cur -> k ->> 't'), -1) ) then
        v_cur := jsonb_set(v_cur, array[k], jsonb_build_object('v', val -> 'v', 't', coalesce(zt_num(val ->> 't'), 0)), true);
        v_changed := true;
      end if;
    end loop;
    if v_changed then
      update zt_users set settings = v_cur,
             settings_at = (extract(epoch from clock_timestamp()) * 1000)::bigint where id = v_user;
    end if;
  end if;
  return jsonb_build_object('ok', true, 'settings', v_cur,
    'at', (select settings_at from zt_users where id = v_user));
exception when others then
  return jsonb_build_object('error', 'server', 'detail', left(sqlerrm, 200));
end;
$$;
drop function if exists public.zt_settings(text, jsonb, bigint);
revoke all on function public.zt_settings(text, jsonb) from public;
grant execute on function public.zt_settings(text, jsonb) to anon, authenticated;

-- Optional: lets you (and later the racing feature) check that a nickname is free without signing in.
create or replace function public.zt_nick_free(p_nick text) returns boolean
language sql security definer set search_path = public as $$
  select not exists (select 1 from zt_users where lower(nick) = lower(btrim(p_nick)));
$$;
revoke all on function public.zt_nick_free(text) from public;
grant execute on function public.zt_nick_free(text) to anon, authenticated;
