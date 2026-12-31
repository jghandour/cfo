Checked by hand (2026-10-26), the TFSA room (when TfsaRoomBookTest's rules moved here): Alex, $5,000 of room at the
start, contributes $1,000 a month through 2026 and takes $4,000 out for a trip on June 1, 2027; 2.5% inflation.

- 2026, the plan's first year: no new room (the opening $5,000 is the year's); only $5,000 of the $12,000 is
  contributed, the room exactly (`contributed` 5,000, nothing left).
- 2027: new room is the year's limit plus last year's withdrawals (none): $7,500 (reference registered/tfsa.json: 2026's
  unrounded $7,177.87 × 1.025, three decimals, = $7,357.32, to the nearest $500 half up). The June withdrawal adds no
  room this year: `roomRemaining` 7,500.
- 2028: $7,500 again ($7,357.32 × 1.025 = $7,541.25, to $7,500) plus 2027's $4,000 withdrawn: new room $11,500, on the
  $7,500 carried in: $19,000.
