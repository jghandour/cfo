---
title: "Land transfer tax"
order: 1
operations:
  - real-property-land-transfer-tax
  - real-property-land-transfer-tax-years
---

The land transfer tax calculator (the `real-property-land-transfer-tax` tool and
`/api/v1/real-property/land-transfer-tax`) works out provincial land transfer tax, Toronto Municipal Land Transfer Tax,
and any first-time homebuyer refunds on a conveyance of land.

Not covered: provinces other than Ontario, municipal land transfer taxes other than Toronto's, Ontario's and Toronto's
Non-Resident Speculation Taxes, pre-2017 provincial conveyances, and pre-March-1-2017 Toronto conveyances.

## Fields

- `LandTransferTaxCalculator.LandTransferTaxRequest.province`: The province where the land is situated; left out, the
  default province.
- `LandTransferTaxCalculator.LandTransferTaxRequest.date`: The date of conveyance / registration.
- `LandTransferTaxCalculator.LandTransferTaxRequest.valueOfTheConsideration`: The value of the consideration for the
  conveyance (the purchase price).
- `LandTransferTaxCalculator.LandTransferTaxRequest.provincial`: Province-specific purchase details; its `_type` is the
  province's code.
- `OntarioPurchase.singleFamilyResidences`: The number of single family residences contained in the land conveyed (0 for
  vacant land or commercial property; left out, 1).
- `OntarioPurchase.toronto`: Whether the land is situated in the City of Toronto and subject to Toronto Municipal Land
  Transfer Tax (left out, false).
- `OntarioPurchase.firstTimePurchasers`: Transferees claiming or sharing in Ontario's first-time homebuyer refund (s.
  9.2(3)) and, where `toronto` is true, Toronto's first-time purchaser rebate (§ 760-60).
- `OntarioPurchase.FirstTimePurchaser.share`: The transferee's ownership share acquired under the conveyance (0 to 1).
- `OntarioPurchase.FirstTimePurchaser.qualifying`: Whether the transferee's share qualifies for the refund (left out,
  true).
