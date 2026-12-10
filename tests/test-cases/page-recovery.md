# Frontend page recovery

Requirements: customer booking flow, BKG-01, BKG-02, PAY-01; requested 4xx/5xx presentation.
Preconditions: frontend running with synthetic catalog responses; no backend or payment credentials required.
The browser fixture supplies synthetic public Movie/genre/Location/settings responses,
and `GET /api/v1/identity/me` as an unauthenticated
401 response. Page rendering, navigation, images and recovery assertions use the
real frontend; authenticated session behavior is tested in the Identity suite.

| ID | Steps / input | Expected result |
|---|---|---|
| UI-ERR-01 | Open an unknown page URL; click Explore movies | 404 uses cinema_stage.jpg; catalog opens |
| UI-ERR-02 | Open /error/403 and /error/503; use Try again and Back to home | Status-specific copy; cinema background for 4xx, maintenance background for 5xx; actions work |
| UI-ERR-03 | Open a Movie with a fixture response that causes a React render failure; return home | The error boundary displays 500 and resets on navigation. The flow sends no purchase mutation. |
| BKG-NAV-01 | Open showtimes, seats or checkout without query parameters | Styled recovery card directs to movie selection; no booking, hold or payment is created |
| BKG-NAV-02 | Open seats with a valid movie but no valid screening; follow recovery link | Movie is retained and its showtimes open |
| PAY-NAV-01 | Open checkout with a valid screening and invalid seats; follow recovery link | Same screening opens for seat selection; invalid seats are removed |
| CAT-NAV-01 | Open showtimes with an unknown movie | 404 screen appears |
| SRH-15/16 | Load canonical Admin and Staff URLs anonymously, then load standalone workspace paths | Canonical URLs require sign-in with the original return path. Standalone paths return the application's 404 view. |
| UI-NAV-01 | Open booking recovery at 375px width | Content fits; required-step action remains accessible |
| BKG-UI-01 | Open a real Movie's showtimes at 1440px and 375px with several results; choose another date | Figma 2:125 banner, poster/details columns and five date shortcuts; date/query update together, real-ID actions, title below header, results and pagination reachable by scrolling |
| BKG-UI-02 | Open real seat selection with a wide Hall at both widths; select/deselect the last column on mobile | Title clears header, legend/actions styled, map scrolls horizontally, selection still works and page end remains reachable |
| BKG-UI-03 | Open owned Booking checkout with server-enabled methods at both widths | Figma 2:565 payment and Booking Summary columns align on desktop and stack on mobile. Summary shows the captured screening, seat labels and VND price. The enabled method and purchase action are accessible. End, refresh and navigation remain reachable. No card fields, service fee or browser payment confirmation. |

Automation: `tests/e2e/testcafe/page-recovery.test.js`.
Layout cases BKG-UI-01–03 use `tests/e2e/testcafe/booking-layout.test.js` with
synthetic API responses and the real frontend; they do not verify provider behavior.
Run with `PAGE_TEST_SUITES=booking-layout` through the same runner.
Run `npm.cmd run test:e2e:pages` from the repository root. The runner starts and
stops an isolated local Vite server automatically and supplies its URL to the tests.
For an already running frontend, use `node tests/test-data/run-testcafe.mjs chrome:headless tests/e2e/testcafe/page-recovery.test.js --hostname 127.0.0.1 --disable-native-automation`.
Only that manual mode uses `FRONTEND_URL` to override the default `http://127.0.0.1:5173`.
