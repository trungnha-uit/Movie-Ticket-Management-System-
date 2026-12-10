import { useEffect, useState } from "react";
import { matchPath, Navigate, Outlet, useLocation } from "react-router-dom";
import { LayoutDashboard, ScanLine, Ticket, Plus } from "lucide-react";
import { currentUser, signOut, type SessionUser } from "../../api/identity-api";
import ErrorPage from "../../shared/error-page";
import WorkspaceLayout from "../../shared/workspace-layout";
import { authPagePath } from "../identity/auth-navigation";
import WorkspacePasswordAction from "../identity/workspace-password-action";

const sections = [
	{ id: "overview", label: "Overview", to: "/staff", icon: LayoutDashboard },
	{ id: "bookings", label: "Sales", to: "/staff/bookings", icon: Ticket },
	{ id: "create-booking", label: "Create Booking", to: "/staff/create-booking", icon: Plus },
	{ id: "checkin", label: "Check-in", to: "/staff/checkin", icon: ScanLine },
];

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

	async function leave() {
		setLeaving(true);
		try { await signOut(); setSession(null); }
		catch { setError("Sign-out failed. Try again."); }
		finally { setLeaving(false); }
	}

	const active = sections.find(section => matchPath(section.to, location.pathname))?.id ?? "overview";
	return (
		<WorkspaceLayout
			workspace="Staff"
			home="/staff"
			fullName={session.fullName}
			roleLabel="Cinema Staff"
			sections={sections}
			active={active}
			onSignOut={leave}
			signingOut={leaving}
			signOutError={error}
			accountActions={<WorkspacePasswordAction />}
			className="bg-[#f5f6fa] text-[#192131] print:block print:h-auto print:overflow-visible print:bg-white"
		>
			<div className="min-h-0 flex-1 overflow-y-auto print:overflow-visible">
				<Outlet context={session.id} />
			</div>
		</WorkspaceLayout>
	);
}
