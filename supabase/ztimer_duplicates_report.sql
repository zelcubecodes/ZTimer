-- ZTimer: duplicate REPORT (read only, changes nothing).
-- Run this in Supabase (Dashboard -> SQL Editor -> New query -> paste -> Run) to see what the server holds.
-- It shows ONE table: one row per puzzle with how many live solves the server has and how many of them look like
-- extra copies. Compare "live_solves" with what you expect (for example about 15,400 in total).
--
--   rounded_twins : a solve saved twice, once with its exact time of day (milliseconds) and once rounded down to the
--                   second (the website only knows seconds). Same puzzle, category, time, penalty, scramble and
--                   second. These are the copies ztimer_cleanup_duplicates.sql can safely remove.
--   exact_twins   : two rows that are identical down to the millisecond. They could be two real solves (for example
--                   times typed in by hand with the same scramble), so they are only COUNTED here and never removed
--                   automatically.

with live as (
  select user_id, uid, puzzle, category, time_ms, penalty, scramble, history, solved_at
  from public.zt_solves
  where not deleted
), pairs as (
  select user_id, puzzle, category, time_ms, penalty, scramble, history, solved_at / 1000 as sec,
         count(*) filter (where solved_at % 1000 <> 0) as ms_rows,
         count(*) filter (where solved_at % 1000 = 0)  as round_rows
  from live
  where solved_at > 0 and length(coalesce(scramble, '')) >= 5
  group by 1, 2, 3, 4, 5, 6, 7, 8
), twins as (
  select puzzle, sum(least(ms_rows, round_rows)) as rounded_twins from pairs group by puzzle
), exact as (
  select puzzle, sum(n - 1) as exact_twins from (
    select puzzle, count(*) as n
    from live
    where solved_at > 0 and length(coalesce(scramble, '')) >= 5
    group by user_id, puzzle, category, time_ms, penalty, scramble, history, solved_at
    having count(*) > 1) e
  group by puzzle
)
select l.puzzle,
       count(*)                          as live_solves,
       coalesce(max(t.rounded_twins), 0) as rounded_twins,
       coalesce(max(x.exact_twins), 0)   as exact_twins
from live l
left join twins t on t.puzzle = l.puzzle
left join exact x on x.puzzle = l.puzzle
group by l.puzzle
union all
select '** TOTAL **', count(*), coalesce((select sum(rounded_twins) from twins), 0), coalesce((select sum(exact_twins) from exact), 0)
from live
order by 1;
