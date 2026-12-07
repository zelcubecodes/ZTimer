
## Update v6 (sync identity, deleted solves, duplicates)

1. Run `ztimer_sync.sql` again (SQL Editor, paste, Run). It is safe to run more than once.
2. Run `ztimer_duplicates_report.sql` to see how many solves the server holds and how many look like rounded copies.
3. Only if the report shows `rounded_twins` above 0: run `ztimer_cleanup_duplicates.sql`. It keeps a backup table first and only turns the extra copies into deleted markers.
