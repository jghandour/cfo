# The corporate attribution rule with a spouse's shares of a corporation related only part of the year

Checked by hand (2026-11-12), from the law before the engine ran: ITA s. 74.4(2), s. 248(1) "specified shareholder" and
its (e), s. 251(2), (3), (5)(b), read in src/test/resources/law/.

Alex (50, active in HoldCo's business) transferred $1,000,000 of property to HoldCo on November 13, 2025 for its 10
common shares, all its issued shares; Sam, his spouse, holds none. OtherCo's 100 common shares (its only class) are a
family trust's (created November 1, 2025; its beneficiaries Alex and Sam, discretionary) until July 1, 2026, when its
rollout gives them all to Alex. Neither corporation is a small business corporation; the prescribed rate is 3% all year.

- 2026, s. 74.4(2)(a): Sam is a designated person (s. 74.5(5)(a), Alex's spouse) throughout the year. She owns no share
  of HoldCo. A specified shareholder of HoldCo in 2026 is one who "owns, directly or indirectly, at any time in the
  year, not less than 10% of the issued shares of any class ... of the corporation or of any other corporation that is
  related to the corporation": the corporation is to be related at the time the shares are owned.
  - January 1 to June 30: by (e), Sam (a discretionary beneficiary) is deemed to own every share the trust owns, all 100
    of OtherCo's common, 100%. But OtherCo isn't related to HoldCo then: HoldCo is controlled by Alex, OtherCo by the
    trust (all its votes); s. 251(2)(c)(i) needs the same controller, (ii) the controllers related, and a trust is
    connected to no one by blood, marriage, common-law partnership or adoption (s. 251(2)(a); its beneficiaries don't
    deal with it at arm's length, s. 251(1)(b), which doesn't relate them). No third corporation relates them (s.
    251(3)). Alex, a discretionary beneficiary, has no right to the shares under a contract, in equity or otherwise (s.
    251(5)(b)): the rollout is the trustees' decision.
  - From July 1: Alex controls both, so they're related (s. 251(2)(c)(i)); the trust owns nothing, and Sam owns none of
    OtherCo's shares.
  - So at no time in 2026 does Sam own 10% of a class of HoldCo or of a corporation then related to it: she isn't a
    specified shareholder, no period is one in which (a) is met, and no interest is deemed: Alex's line 12100 nil. (Had
    OtherCo's shares counted on a day it wasn't related, Sam's 100% from January 1 would make her one, and the deemed
    interest would be (d) $1,000,000 x 3% x 365/365 = $30,000, nothing coming off: no dividends, (e) to (g) nil.)
- 2027: OtherCo is Alex's, related all year; Sam owns none of either: nothing deemed.

Only the corporate attribution (Alex's line 12100, nil both years) is checked here; the rest of the response is the
engine's.
