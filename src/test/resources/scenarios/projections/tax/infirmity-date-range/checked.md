Checked by hand from ITA ss. 118(1)(a) C, 118(1)(d) ("at any time in the year") and 2026 federal/Ontario tables before
running the engine:

Couple Alex (`p1`) and Sam (`p2`) with adult dependant Jordan (`child`, born 2000-01-01), 2026–2028 (`lifeExpectancy:
52`, zero inflation/return). Alex transfers `$70,000` net each year from `rrsp` (`$100,000` gross after 30% withholding
-> `$30,000` withheld, `$70,000` to `chequing`).
- Sam (`p2`): `infirmFrom: "2027-07-01"`, `infirmTo: "2027-07-01"` -> infirm ONLY in 2027.
- Jordan (`child`): `infirmFrom: "2027-12-31"` (open-ended) -> NOT infirm in 2026, infirm in 2027 (overlaps Dec 31) and
  2028.

Gross tax every year on `$100,000`: Federal `$16,696.01`, Ontario `$6,940.47` + `$750.00` OHP (surtax threshold `$5,818`
never exceeded).

- 2026 (neither Sam nor Jordan infirm):

  - Federal credits: `($16,452 + $16,452) × 14% = $4,606.56` -> Net federal tax `$12,089.45`.
  - Ontario credits: `($12,989 + $11,029) × 5.05% = $1,212.91` (`$1,212.909`) -> Ontario tax `$5,727.56 + $750.00 =
    $6,477.56`.
  - Total 2026 tax: `$18,567.01`; `$30,000` withheld leaves `$11,432.99` refunded in 2027.
- 2027 (both Sam on 2027-07-01 and Jordan on 2027-12-31 infirm at a time in the year):

  - Federal spouse amount adds `infirmAddition` `$2,740` (`$19,192`, line 30300, ITA s. 118(1)(a) C); Jordan adds
    `$8,773` caregiver adult (line 30450, ITA s. 118(1)(d)). Credit base `$44,417` (`<= $58,523`, top-up `$0`) × `14% =
    $6,218.38` -> Net federal tax `$10,477.63` (`$1,611.82` less than 2026: `$383.60 + $1,228.22`).
  - Ontario adds `$0` for infirm spouse (`infirmSpouse: false`), `$6,122` caregiver for Jordan (ON58185, s. 9(6.1)).
    Credit base `$30,140 × 5.05% = $1,522.07` -> Ontario tax `$5,418.40 + $750.00 = $6,168.40` (`$309.16` less than
    2026).
  - Total 2027 tax: `$16,646.03` (`$1,920.98` less than 2026); `$30,000` withheld leaves `$13,353.97` refunded in 2028.
- 2028 (Sam no longer infirm after `2027-07-01`; Jordan still infirm):

  - Federal credits drop Sam's `$2,740`: `($16,452 + $16,452 + $8,773) × 14% = $41,677 × 14% = $5,834.78` -> Net federal
    tax `$10,861.23` (`+$383.60` vs 2027).
  - Ontario tax unchanged from 2027: `$6,168.40`.
  - Total 2028 tax: `$17,029.63` (`+$383.60` vs 2027; `$1,537.38` less than 2026); `$30,000` withheld leaves
    `$12,970.37` final-return refund owed to `p1`'s estate.
