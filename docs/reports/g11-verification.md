# G11 verification

## Recovery and workspace routes

Chrome TestCafe passed 33 cases across page recovery, Admin workspace and Staff
check-in. Recovery checks assert no purchase API mutations for missing input,
invalid seats and render failures. Canonical deep links preserve the sign-in
return path, workspace children retain their layouts, and standalone paths show
404. This run used synthetic API responses for browser coverage. Backend
authorization and Staff Cinema scope have separate integration checks.
