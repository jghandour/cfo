Checked by hand when added (2026-10-26): transfer-rrsp-room with RRSP_NEW_ROOM in place of RRSP_ROOM: only the year's
new room, spread evenly over the year's twelve payments.

- 2026: no new room (the start year's room is the opening $10,000, which RRSP_NEW_ROOM leaves alone): nothing moves, the
  $10,000 stays unused (roomRemaining 10,000).
- 2027 and 2028: the new room, 18% (registered/rrsp.json) of the year before's $100,000 earned income = $18,000, twelve
  payments of $1,500, deducted (as in transfer-rrsp-room's later years); the opening $10,000 still unused.
- 2028: Alex's death, the RRSP's $36,000 taxed on the final return.
