# Movie Ticket Management System Context

This repository contains the university project, its supporting requirements and planning documents, and its verification assets.

## Project language

**Project repository**:
The Git repository containing the movie-ticket application and its academic project materials.
_Avoid_: workspace, random folder

**Test case**:
A documented test scenario with preconditions, steps, test data, and expected results for one verifiable behavior.
_Avoid_: test note, checklist item

**Test artifact**:
Generated evidence or output from test execution, such as screenshots, videos, and reports.
_Avoid_: test case, test specification

**Project document**:
A source requirement, planning, design, or report file used to explain or manage the university project.
_Avoid_: generated artifact

**Business module**:
A cohesive area of project behavior with its own responsibilities, rules, and public interfaces, such as Booking or Payment.
_Avoid_: microservice, technical folder

**Modular monolith**:
A single deployable application whose business behavior is separated into explicit internal modules.
_Avoid_: microservices, one giant undivided application

**Application contract**:
The agreed interface through which one module requests behavior from another module.
_Avoid_: direct repository access, hidden dependency

**Test environment**:
An isolated runtime and database used to execute automated tests without changing development data.
_Avoid_: production environment, developer database

**Ticket**:
A confirmed proof of purchase for one Booking, with one QR code covering all of its purchased seats.
_Avoid_: per-seat QR

**Check-in**:
A staff-confirmed admission of a specified number of people using a Ticket for its Showtime. A Ticket may cover multiple check-ins by groups arriving separately.
_Avoid_: scan alone, full-ticket consumption

**Remaining admissions**:
The number of admissions usable now on a Ticket: original purchased-seat count minus actual admissions, successfully refunded seats, and seats blocked by unresolved refund requests.
_Avoid_: available seats, remaining seat holds

**Provider identity**:
A link between an application account and its identity at an external sign-in provider, allowing later sign-ins to recover the same Customer.
_Avoid_: separate social Customer, email-only account merge

**Suspended account (`SUSPENSE`)**:
An account temporarily blocked by Admin from signing in or continuing an existing session, while retaining its identity, Bookings and Tickets.
_Avoid_: deleted Customer, cancelled Booking

**Booking and scheduling settings**:
The Admin-controlled, system-wide maximum seats per Booking (`max_seats`), seat-hold duration in minutes (`m_seat_holds`), Showtime buffer in minutes (`m_movie_gap`), and refund advance notice in minutes (`m_refund`).
_Avoid_: per-Cinema booking settings, Cinema check-in window

**Customer refund request**:
A Customer's request to return all or part of a paid Booking's purchase amount, subject to eligibility checks and an Admin decision.
_Avoid_: completed refund, direct Ticket cancellation

**Refund approval**:
An Admin's recorded decision authorizing an eligible Customer refund request to proceed to refund processing.
_Avoid_: refund completion, proof of returned money

**Refund admission block**:
A restriction preventing the requested portion of a Ticket from being used for admission while its refund request is unresolved. It does not make the corresponding BOOKED seats available for sale.
_Avoid_: Seat Hold, released seat

**Refund dispatch claim**:
Historical evidence that an approved Customer refund may already have been sent to its payment provider. Reconciliation uses that original operation identity and evidence.
_Avoid_: refund completion, authority to send another refund

**Manual refund confirmation**:
The recorded Admin confirmation of an actual completed transfer for an approved Customer refund request. It records the transfer reference, occurrence time, and original capture quote.
_Avoid_: refund approval, provider callback

**Payment reconciliation reversal**:
A refund or cancellation required to resolve a payment outcome, such as a late successful payment whose seats cannot be fulfilled.
_Avoid_: Customer refund request, Customer cancellation

**Counter Booking**:
A Booking created by authorized Cinema Staff for a group buying in person, with the buyer's details recorded separately from the Staff account. The buyer need not have a Customer account.
_Avoid_: Staff-owned Customer Booking, shared guest account

**Cash receipt**:
The auditable record of cash collected for a Counter Booking and confirmed by authorized Cinema Staff.
_Avoid_: provider webhook, bank-transfer confirmation

**Staff Cinema assignment**:
The single Cinema assigned to a Staff member by Admin, defining that Staff member's counter-sale and counter-Ticket printing scope.
_Avoid_: browser-selected Cinema, Customer ownership

**Staff provisioning**:
An Admin creates an active Cinema Staff account with an initial password.
The Staff member receives Cinema-specific access through a separate assignment.
_Avoid_: public registration, role promotion

**Workspace password change**:
An authenticated Admin or Cinema Staff member replaces their own password after
confirming their current password in the dashboard.
_Avoid_: Forgot password, profile edit

**Staff password reset**:
An authenticated Admin sets a replacement password for an existing Cinema Staff
account from Users. The Staff account keeps its role, status and Cinema assignment.
_Avoid_: Customer recovery, Staff provisioning, account reactivation

**Operating cost input**:
A documented cost amount recorded for a Cinema and reporting period as an input to the profit report.
_Avoid_: payroll calculation, inventory management

**External concession revenue input**:
A concession-revenue total recorded by Admin for a Cinema and reporting period from external source documents.

**Online concession purchase**:
The food or drink items paid with an online Booking and collected at check-in. Each item has a purchased quantity and original unit price.

**Transaction occurrence time**:
The trusted time a collection or refund actually occurred at its provider, or the server-recorded cash collection time for a counter receipt, distinct from when the application later receives or verifies evidence.
_Avoid_: webhook arrival time, Booking creation time

**Recognition period**:
The reporting period to which a verified source amount or documented adjustment is allocated under the report's agreed basis, distinct from when the source was received.
_Avoid_: webhook arrival period, Booking creation period

**Closed report snapshot**:
An immutable finalized report for its period and filters, retaining its cutoff, version, source references and calculated results.
_Avoid_: live dashboard query, editable historical report

**Captured refund policy**:
The refund advance-notice duration agreed for a Booking when its seat hold is created, retained when system settings later change.
_Avoid_: latest global refund setting, seat-hold deadline

**Settings version**:
A single immutable publication of the four system-wide Booking and Scheduling settings, identified by its version, effective time and publishing Admin. A Booking or Showtime retains its applicable version and captured values after subsequent publications.
_Avoid_: current value applied retroactively, per-Cinema booking policy

**Last intentional access**:
The most recent authorized, deliberate retrieval of a transaction's details or export, distinct from automated backup, scheduled maintenance or aggregate reads.
_Avoid_: last backup time, last aggregate query

**Long-term transaction archive**:
A retained historical transaction group and its supporting evidence preserved for later retrieval, distinct from an Archived Movie's catalog status.
_Avoid_: Archived Movie, expired Ticket, deleted purchase

**Captured screening**:
The Movie, Hall, timing and seat price agreed when a Booking's seat hold is created, retained as the reference for that purchase after later schedule edits.
_Avoid_: latest schedule applied to an earlier purchase, extended hold

**Report view**:
The materialized result of a filtered Admin report with its own ID, version and
cutoff. Report export reads that same result. A view may combine drafts and
closed report snapshots from the selected scope.
_Avoid_: closed report snapshot, live spreadsheet query

**Reporting adjustment**:
A source-backed posting on the first day of the next open period after a
closed source period, preserving the original date and recognition basis.
_Avoid_: reopening a report, replacing the original transaction
