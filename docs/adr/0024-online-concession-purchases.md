# Sell concessions during online checkout

The owner approved online concession sales with pickup at the first successful
check-in. This updates the online pricing and refund rules in ADR 0014. Staff
sees the purchased items and quantities in the admission receipt. Pickup uses
that receipt without a separate fulfilment workflow or inventory.

Booking captures server-priced items in VND before the first Payment Attempt.
The attempt validates the quoted revision under the Booking lock and freezes
the selection through failed attempts and retries. The same verified purchase
issues one Ticket with the original item lines. The counter purchase price is
the sum of captured seat prices. The service fee is zero.

Partial customer refunds cover the selected historic seat prices. The request
that refunds all remaining seats includes the full concession amount. If other
pending requests would exhaust the remaining seats, wait for their resolution
before requesting those last seats. System reversal of a failed-fulfilment
capture covers the original charge.

BM22 tracks the verified combined charge and refund by occurrence. BM23 posts
the ticket portion to A and the concession portion to B by Showtime month.
External B inputs cover concession activity outside the application. Closed
periods preserve their original snapshots and post late adjustments under ADR 0015.
