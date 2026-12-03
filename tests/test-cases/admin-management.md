# Admin account and Booking management

Scope: owner decision 2026-10-24, ID-04, Identity and Booking read contracts.
These cases describe the existing read-only Booking workspace. The 2026-11-16
decision [ADR 0009](../../docs/adr/0009-customer-refund-approval.md) now authorizes
Customer refund requests with Admin review, planned separately in
[REF-01–12](customer-refunds.md) for G9. It grants no arbitrary Admin cancellation;
refund/cancellation email notifications remain deferred. ADM-M07's existing UI
assertion is not evidence that refund handling has been implemented.

| Case | Expected result | Automation |
|---|---|---|
| ADM-M01 | Original sidebar groups/brand/footer remain; Overview is default; Movie/User/Booking are child routes; old section anchors are removed; navigation preserves the sidebar node and document without additional session checks; a render failure still recovers through client navigation | TestCafe |
| ADM-M02 | User list shows all roles/statuses through server pages; search filters name/email, including beyond first page | Unit + TestCafe |
| ADM-M03 | Update to SUSPENSE is CSRF protected and persists on the same account; repeated status is a no-op | Unit + Security + Integration + TestCafe |
| ADM-M04 | Suspended accounts cannot use password or Google login, current sessions fail on next request; restoring ACTIVE requires a fresh login | Unit + Integration |
| ADM-M05 | Admin cannot update their own status or activate an unverified Customer; unknown account, invalid status and pending verification fail without writes | Unit + TestCafe |
| ADM-M06 | Anonymous and Customer/Staff cannot list or update; missing CSRF fails; 401/403 removes browser content | Security + TestCafe |
| ADM-M07 | Booking list includes old and unconfirmed/cancelled records, preserves original currency/amount, supports all pages; no cancellation control exists | Unit + TestCafe |
| ADM-M08 | Lists handle empty responses, errors/retry, status-write failure without fake success, and mobile navigation | TestCafe |
| ADM-M09 | Authorized Admin preloads default sections only; a cached User list renders while a simulated 2.5-second refresh is pending; prefetch and the visible reader share in-flight requests | Frontend store + TestCafe |
| ADM-M10 | Late reads cannot undo successful status changes; page/search keys are isolated; leaving Admin and 401/403 clear cached data, and another Admin visit starts with an empty store | Frontend store + TestCafe |
| ADM-M11 | A transient background refresh failure retains the last successful result with an explicit retry notice; retry can replace it with fresh data | Frontend store |
| ADM-M12 | Only a signed-in Admin with CSRF can create Staff. Two concurrent submissions of the same email create one active Staff account, even when the request supplies an Admin role. Staff can sign in and receives no Cinema assignment until authorized separately. | Security + PostgreSQL/MockMvc |
| ADM-M13 | Add Staff retains inputs after an email conflict, refreshes the list after success and shows Assign Cinema for the new account. | TestCafe |

Apply V2 only to the dedicated integration database when running automated checks.
No test should update accounts or send email against the deployed project database.
