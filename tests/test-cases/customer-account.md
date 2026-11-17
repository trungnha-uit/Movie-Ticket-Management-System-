# Customer account acceptance cases

Target baseline updated 2026-11-17 by [ADR 0011](../../docs/adr/0011-customer-profile-and-password-reset-roles.md).
ACC-03/11/12 below now specify Customer-only editing; the existing executable
`IdentityProfileTests`, integration role-update cases and TestCafe Admin/Staff
edit-success cases still implement the former contract and must change in G2.
Automation names describe the intended test layer, not a Pass result for the new
baseline. See [IAR-01–12](identity-role-boundaries.md); all new role cases are Not Run.

| Case | Requirement | Expected behavior | Automation |
|---|---|---|---|
| ACC-01 | ID-02/05 | User icon opens `/account`; anonymous access returns to login | TestCafe |
| ACC-02 | ID-05 | Customer edits name/phone; trimmed fields persist; verified email remains read-only | Unit + Integration + TestCafe |
| ACC-03 | ID-04/05 | Only active authenticated Customer edits their own name/phone; Admin/Staff direct mutations, invalid fields, suspended accounts, missing CSRF and unauthenticated requests cannot change profile; role/email stay unchanged | Unit + Security + Integration; G2 alignment pending |
| ACC-04 | ID-02/05 | Saving refreshes current session version; same Customer ID/email/provider links preserved | Integration |
| ACC-05 | TCK-01/02 | Only principal's confirmed Booking tickets returned; no ID selection from client | Unit + Integration |
| ACC-06 | TCK-01/03 | Partial QR uses authoritative E=N-A-R-B; pending blocks with E=0 show awaiting refund rather than USED, full refund is distinguished from real usage, and ordinary expired/USED labels remain accurate | Unit + TestCafe; G7/G9 refund alignment pending |
| ACC-07 | TCK-02 | Upcoming/open-window Tickets remain visible regardless of purchase age; after check-in closes, history includes through Showtime start+30×24h inclusive, then omits without deletion. ADR 0016 replaces issuance-date filtering; G7 alignment pending | Unit + API; SRH-11–14 Not Run |
| ACC-08 | TCK-03 | Closing instant inclusive; after closing expired using Cinema-specific configuration/server time | Unit |
| ACC-09 | TCK-01 | QR recovery preserves original token; missing/wrong key, changed ciphertext or hash do not expose a QR | Unit |
| ACC-10 | ID-05/TCK-02 | Profile/ticket layout fits mobile; All/Upcoming/Used & expired filters select matching cards | TestCafe |
| ACC-11 | ID-02/04/05 | Admin/Staff menus have no Edit profile action; Admin retains authorized dashboard navigation, Staff dashboard follows its separate G8 implementation status. Customer retains account navigation/editing | TestCafe; G2 alignment pending |
| ACC-12 | ID-02/05 | Admin/Staff direct account navigation offers no editable profile form or Customer tickets/requests; identity/workspace menu still closes after navigation, outside click, leaving focus and Escape, and fits mobile | TestCafe; G2 alignment pending |
| ACC-13 | ID-02/04 | Clicking profile while the session lookup is pending cannot open login; after a valid Identity response, Admin/Staff get the role dropdown | TestCafe |
| ACC-14 | ID-02 | Identity errors or malformed responses offer retry without login navigation; confirmed 401 makes the icon a sign-in link; successful logout clears the role menu and opens login | TestCafe |

UI tests use mock responses only; real Identity persistence/security tests are opt-in
and require the isolated PostgreSQL database. Ticket issuance and actual staff
admission are not exercised by the account page suite.
