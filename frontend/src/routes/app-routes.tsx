import { Route, Routes, useLocation } from "react-router-dom";
import { lazy, Suspense } from "react";
import Page from "../cinema-discovery";
import MovieShowtime from "../movie-showtime";
import MovieList from "../features/catalog/movie-list";
import SeatSelection from "../features/booking/seat-selection";
import TicketCheckout from "../features/payment/ticket-checkout";
import AuthLayout from "../features/identity/auth-layout";
import AuthPage from "../features/identity/auth-page";
import AccountPage from "../features/identity/account-page";
import StaffRoute from "../features/staff/staff-route";
import StaffCheckIn from "../features/staff/staff-check-in";
import AdminRoute from "../features/identity/admin-route";
import { AdminOverviewPanel } from "../features/admin/admin-dashboard";
import { AdminUsersPanel, AdminBookingsPanel } from "../features/admin/admin-workspace";
import AdminMoviesPanel from "../features/admin/admin-movies";
import AdminSettings from "../features/admin/admin-settings";
import ArchiveLookup from "../features/admin/archive-lookup";
import ErrorPage from "../shared/error-page";
import PageErrorBoundary from "../shared/page-error-boundary";

const CreateCounterBooking = lazy(() => import("../features/staff/create-counter-booking"));
const CounterBookings = lazy(() => import("../features/staff/counter-bookings"));
const AdminReports = lazy(() => import("../features/admin/admin-reports"));
const AdminRefunds = lazy(() => import("../features/admin/admin-refunds"));
const AdminShowtimes = lazy(() => import("../features/admin/admin-showtimes"));
const AdminVenues = lazy(() => import("../features/admin/admin-venues"));

export default function AppRoutes() {
	const location = useLocation();
	return (
		<PageErrorBoundary resetKey={location.pathname + location.search}>
		<Routes>
			<Route path="/" element={<Page />} />
			<Route path="movie-showtime" element={<MovieShowtime />} />
			<Route path="movie-list" element={<MovieList />} />
			<Route path="seat-selection" element={<SeatSelection />} />
			<Route path="ticket-checkout" element={<TicketCheckout />} />
			<Route path="account" element={<AccountPage />} />
			<Route path="staff" element={<StaffRoute />}>
				<Route index element={<StaffCheckIn key="staff-overview" overview />} />
				<Route path="checkin" element={<StaffCheckIn key="staff-checkin" />} />
				<Route path="create-booking" element={<Suspense fallback={<p role="status">Loading counter sales...</p>}><CreateCounterBooking /></Suspense>} />
				<Route path="bookings" element={<Suspense fallback={<p role="status">Loading counter sales...</p>}><CounterBookings /></Suspense>} />
			</Route>
			<Route path="admin" element={<AdminRoute />}>
				<Route index element={<AdminOverviewPanel />} />
				<Route path="dashboard" element={<AdminOverviewPanel />} />
				<Route path="users" element={<AdminUsersPanel />} />
				<Route path="bookings" element={<><ArchiveLookup /><AdminBookingsPanel /></>} />
				<Route path="reports" element={<Suspense fallback={<p role="status">Loading reports...</p>}><AdminReports /></Suspense>} />
                <Route path="refunds" element={<Suspense fallback={<p role="status">Loading refund requests...</p>}><AdminRefunds /></Suspense>} />
				<Route path="movies" element={<AdminMoviesPanel />} />
				<Route path="settings" element={<AdminSettings />} />
				<Route path="showtimes" element={<Suspense fallback={<p role="status">Loading Showtimes...</p>}><AdminShowtimes /></Suspense>} />
				<Route path="venues" element={<Suspense fallback={<p role="status">Loading venues...</p>}><AdminVenues /></Suspense>} />
			</Route>
			<Route element={<AuthLayout />}>
				<Route path="login" element={<AuthPage key="login" mode="login" />} />
				<Route path="register" element={<AuthPage key="register" mode="register" />} />
				<Route path="forgot-password" element={<AuthPage key="forgot-password" mode="forgot-password" />} />
				<Route path="reset-password" element={<AuthPage key="reset-password" mode="reset-password" />} />
			</Route>
			<Route path="error/:status" element={<ErrorPage />} />
			<Route path="404" element={<ErrorPage status={404} />} />
			<Route path="500" element={<ErrorPage status={500} />} />
			<Route path="*" element={<ErrorPage status={404} />} />
		</Routes>
		</PageErrorBoundary>
	);
}
