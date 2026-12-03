import { useEffect, useState } from "react";
import { Link, Navigate, NavLink, Outlet, useLocation } from "react-router-dom";
import { LayoutDashboard, ScanLine, Ticket, Plus } from "lucide-react";
import { currentUser, signOut, type SessionUser } from "../../api/identity-api";
import ErrorPage from "../../shared/error-page";
import { authPagePath } from "../identity/auth-navigation";

export default function StaffRoute() {
	const location = useLocation();
	const [session, setSession] = useState<SessionUser | null>();
	const [error, setError] = useState("");
	const [attempt, setAttempt] = useState(0);
	const [leaving, setLeaving] = useState(false);
	useEffect(() => {
		const controller = new AbortController();
		currentUser(controller.signal).then(user => {
			if (!controller.signal.aborted) setSession(user);
		}).catch(() => {
			if (!controller.signal.aborted) setError("Staff access could not be verified.");
		});
		return () => controller.abort();
	}, [attempt]);

	if (session === undefined) return <main className="grid min-h-dvh place-content-center p-6">
		{error ? <div role="alert"><p>{error}</p><button onClick={() => { setError(""); setAttempt(value => value + 1); }}>Try again</button></div>
			: <p role="status">Checking Staff access...</p>}
	</main>;
	if (!session) return <Navigate replace to={authPagePath("login", location.pathname + location.search)} />;
	if (session.role !== "CINEMA_STAFF") return <ErrorPage status={403} />;

	const navClass = ({ isActive }: { isActive: boolean }) => "flex min-h-11 items-center gap-3 rounded-lg px-3 text-sm no-underline " +
		(isActive ? "bg-[#203a39] font-semibold text-[#a9e4d9]" : "text-[#aeb8c7] hover:bg-[#1b2533] hover:text-white");
	async function leave() {
		setLeaving(true);
		try { await signOut(); setSession(null); }
		catch { setError("Sign-out failed. Try again."); }
		finally { setLeaving(false); }
	}

	return <div className="min-h-dvh bg-[#f3f4f6] text-[#192131] md:grid md:grid-cols-[224px_minmax(0,1fr)] print:block print:bg-white">
		<aside className="bg-[#121722] px-4 py-5 text-white md:flex md:flex-col md:gap-6 print:hidden">
			<Link to="/staff" className="mb-4 inline-block px-3 text-xl font-semibold text-white no-underline">framewise</Link>
			<nav aria-label="Staff workspace" className="flex flex-wrap gap-2 md:flex-col">
				<NavLink end to="/staff" className={navClass}><LayoutDashboard size={18} aria-hidden="true" />Overview</NavLink>
				<NavLink to="/staff/bookings" className={navClass}><Ticket size={18} aria-hidden="true" />Sales</NavLink>
				<NavLink to="/staff/create-booking" className={navClass}><Plus size={18} aria-hidden="true" />Create Booking</NavLink>
				<NavLink to="/staff/checkin" className={navClass}><ScanLine size={18} aria-hidden="true" />Check-in</NavLink>
			</nav>
		</aside>
		<div className="min-w-0">
			<header className="flex min-h-[72px] flex-wrap items-center justify-between gap-3 border-0 border-b border-solid border-[#e3e7ee] bg-white px-4 py-3 sm:px-8 print:hidden">
				<span className="text-sm text-[#4c576a]">Staff workspace</span>
				<div className="flex flex-wrap items-center gap-4 text-sm">
					<span>{session.fullName}</span>
					<button type="button" onClick={leave} disabled={leaving} className="min-h-11 cursor-pointer rounded-lg border-0 bg-[#f3f4f6] px-3 font-semibold text-[#192131]">Sign out</button>
				</div>
			</header>
			{error && <p role="alert" className="px-4 text-red-800 sm:px-8 print:hidden">{error}</p>}
			<Outlet context={session.id} />
		</div>
	</div>;
}
