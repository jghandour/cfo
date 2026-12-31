Checked by hand when added (2026-12-08), worked from the request before the engine ran, from ITA s. 118.1(1) "total
charitable gifts" (c)(i)(A) and s. 118.1(3).

Alex and Sam marry on July 1, 2026 (a union starting in the plan). A $1,000 gift on March 2 names Alex as its donor
(accepted by `DonorNamedWhereNotSpouses`); it is made before the marriage, when Alex and Sam are not spouses, so it is
Alex's own gift (`ownGifts`), not pooled. A $1,000 gift on September 1 has no donor; it is made after the marriage, so
it is the couple's pool.

- Sam ($60,000 of non-eligible dividends, $69,000 grossed up) claims the $1,000 pool: federal credit $200 × 14% + $800 ×
  29% = $260.00, Ontario's $200 × 5.05% + $800 × 11.16% = $99.38, `donationCredit` $359.38.
- Alex ($10,000 of non-eligible dividends) has nil tax for a credit to reduce, so Alex's own $1,000 is not claimed in
  2026 and carries forward as Alex's own (`ownGiftsCarriedForward`). Without the date check on `isOwnGift`, the March 2
  gift would have been pooled with the September 1 gift on Sam's return.
