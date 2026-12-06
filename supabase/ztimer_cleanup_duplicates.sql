-- ZTimer: remove the extra copies of solves that were saved twice (run ztimer_sync.sql v6 first).
-- Run ztimer_duplicates_report.sql first so you know what will happen. Safe to run again.
--
-- What it removes: ONLY a "rounded twin" - the same solve saved under a second id with its time of day rounded down
-- to the second (puzzle, category, time, penalty, scramble and second all equal, and the other copy has the exact
-- millisecond). The exact copy always stays. Each exact copy can explain at most ONE rounded twin, so if you really
-- have two identical solves they both stay.
-- What it never touches: any solve that has no rounded twin, and rows that are identical down to the millisecond.
--
-- It is not a hard delete: the extra copies become "deleted" markers, so the app and the website remove them too the
-- next time they sync. A full backup of the solves table is kept first (zt_solves_backup_pre_cleanup); to undo,
-- see the last lines of this file.

create table if not exists public.zt_solves_backup_pre_cleanup as table public.zt_solves with no data;
insert into public.zt_solves_backup_pre_cleanup
  select s.* from public.zt_solves s
  where not exists (select 1 from public.zt_solves_backup_pre_cleanup b where b.user_id = s.user_id and b.uid = s.uid);
alter table public.zt_solves_backup_pre_cleanup enable row level security;
revoke all on public.zt_solves_backup_pre_cleanup from anon, authenticated;

with live as (
  select user_id, uid, puzzle, category, time_ms, penalty, scramble, history, solved_at, updated_at,
         (solved_at % 1000 = 0) as is_round, solved_at / 1000 as sec
  from public.zt_solves
  where not deleted and solved_at > 0 and length(coalesce(scramble, '')) >= 5
), exact_n as (
  select user_id, puzzle, category, time_ms, penalty, scramble, history, sec, count(*) as n
  from live where not is_round
  group by 1, 2, 3, 4, 5, 6, 7, 8
), rounded as (
  select l.user_id, l.uid,
         row_number() over (partition by l.user_id, l.puzzle, l.category, l.time_ms, l.penalty, l.scramble, l.history, l.sec
                            order by l.updated_at, l.uid) as rn,
         e.n
  from live l
  join exact_n e using (user_id, puzzle, category, time_ms, penalty, scramble, history, sec)
  where l.is_round
), victims as (
  select user_id, uid, row_number() over (order by user_id, uid) as k from rounded where rn <= n
)
update public.zt_solves s
   set deleted = true,
       updated_at = clock_timestamp() + v.k * interval '1 microsecond'
  from victims v
 where s.user_id = v.user_id and s.uid = v.uid;

-- how many were removed (this is the row you will see after running)
select count(*) as extra_copies_removed
from public.zt_solves s
join public.zt_solves_backup_pre_cleanup b on b.user_id = s.user_id and b.uid = s.uid
where s.deleted and not b.deleted;

-- TO UNDO (only if something looks wrong): run these two lines on their own.
--   update public.zt_solves s set deleted = false, updated_at = clock_timestamp()
--     from public.zt_solves_backup_pre_cleanup b where b.user_id = s.user_id and b.uid = s.uid and not b.deleted and s.deleted;
