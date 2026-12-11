import { useEffect, useState, type FormEvent } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { ScanLine } from "lucide-react";
import { readQrImage } from "./read-qr-image";
import {
	confirmCheckIn, getStaffDashboard, previewTicket,
	type PickupItem, type Preview, type Scan, type StaffDashboard, type StaffShowtime,
} from "../../api/staff-check-in";

const time = new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeStyle: "short", timeZone: "Asia/Ho_Chi_Minh" });
const format = (value: string) => time.format(new Date(value));
const card = "min-w-0 rounded-xl border border-solid border-[#e2e7ee] bg-white p-5 sm:p-6";
const input = "box-border min-h-11 w-full rounded-lg border border-solid border-[#cbd3df] bg-white px-3 py-2 text-base text-[#192131] focus-visible:outline-2 focus-visible:outline-[#137b70]";
const action = "inline-flex min-h-11 cursor-pointer items-center justify-center gap-2 rounded-lg border-0 bg-[#11766c] px-4 text-sm font-semibold text-white no-underline hover:bg-[#0b6159] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#137b70] disabled:cursor-not-allowed disabled:opacity-60";

const messages: Record<string, string> = {
	VALID: "Ticket valid",
	PARTIALLY_USED: "Ticket partially checked in",
	FULLY_USED: "All admissions have been used.",
	INVALID_QR: "No paid online ticket matches this QR.",
	WRONG_SHOWTIME: "This ticket belongs to a different showtime.",
	INVALID_SHOWTIME: "This showtime is unavailable for check-in.",
	CHECK_IN_TOO_EARLY: "Check-in has not opened.",
	CHECK_IN_TOO_LATE: "Check-in has closed.",
	AWAITING_REFUND: "Remaining admissions are blocked by a pending refund.",
	REFUNDED: "This ticket has been refunded.",
	EXCEEDS_REMAINING: "The group exceeds the remaining admissions. Preview the ticket again.",
};

function AdmissionForm({ selected, lockShowtime }: { selected: StaffShowtime; lockShowtime: (locked: boolean) => void }) {
	const [token, setToken] = useState("");
	const [count, setCount] = useState("");
	const [scan, setScan] = useState<{ input: Scan; preview: Preview } | null>(null);
	const [pending, setPending] = useState<{ key: string; payload: Scan & { count: number } } | null>(null);
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState("");
	const [notice, setNotice] = useState("");
	const [pickup, setPickup] = useState<PickupItem[]>([]);
	const rights = scan?.preview.rights;
	const canConfirm = scan?.preview.result === "VALID" || scan?.preview.result === "PARTIALLY_USED";

	async function preview(readCode: () => string | Promise<string>) {
		if (busy || pending) return;
		setBusy(true);
		setError("");
		setNotice("");
		setPickup([]);
		setScan(null);
		setCount("");
		try {
			const qrToken = (await readCode()).trim();
			if (!qrToken) throw new Error("Enter a ticket code or choose an image.");
			setToken(qrToken);
			const payload = { showtimeId: selected.id, qrToken };
			setScan({ input: payload, preview: await previewTicket(payload) });
		}
		catch (failure) { setError(failure instanceof Error ? failure.message : "Preview failed. Try again."); }
		finally { setBusy(false); }
	}

	async function confirm(event: FormEvent) {
		event.preventDefault();
		if (busy || !scan || !rights || !canConfirm) return;
		const people = Number(count);
		if (!pending && (!Number.isInteger(people) || people < 1 || people > rights.remainingAdmissions)) {
			setError("Enter a whole number within the remaining admission count.");
			return;
		}
		const request = pending ?? { key: crypto.randomUUID(), payload: { ...scan.input, count: people } };
		setPending(request);
		lockShowtime(true);
		setBusy(true);
		setError("");
		try {
			const receipt = await confirmCheckIn(request.payload, request.key);
			setPending(null);
			lockShowtime(false);
			setScan(null);
			setCount("");
			if (receipt.result === "ACCEPTED") {
				setPickup(receipt.pickupItems ?? []);
				const remaining = receipt.remainingAdmissions === null ? "" : " " + receipt.remainingAdmissions + " remaining.";
				setNotice(receipt.admittedCount + " checked in." + remaining);
			} else setError(messages[receipt.result] ?? "Check-in was declined. Preview the ticket again.");
		} catch (failure) {
			setError((failure instanceof Error ? failure.message : "Confirmation failed.") + " Retry this confirmation before starting another group.");
		} finally { setBusy(false); }
	}

	return <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
		<form onSubmit={event => { event.preventDefault(); void preview(() => token); }} className={card}>
			<h2 className="m-0 flex items-center gap-2 text-lg"><ScanLine size={20} aria-hidden="true" />Ticket QR</h2>
			<label className="my-3 block text-sm font-semibold" htmlFor="staff-qr-image">Upload QR image</label>
			<input id="staff-qr-image" type="file" accept="image/png,image/jpeg,image/webp" disabled={busy || !!pending}
				className={input + " file:mr-3 file:cursor-pointer file:rounded file:border-0 file:bg-[#e6f4ef] file:px-2 file:py-1 file:text-[#125f55]"}
				onChange={event => {
					const file = event.currentTarget.files?.[0];
					event.currentTarget.value = "";
					if (file) {
						setToken("");
						void preview(() => readQrImage(file));
					}
				}} />
			<label className="my-3 block text-sm font-semibold" htmlFor="staff-qr">Enter QR code manually</label>
			<input id="staff-qr" className={input} value={token} required maxLength={512}
				autoComplete="off" autoCapitalize="off" spellCheck={false} disabled={busy || !!pending}
				onChange={event => { setToken(event.target.value); setScan(null); setNotice(""); setPickup([]); setError(""); }} />
			<p className="mt-2 text-sm text-[#4c576a]">Scan with a keyboard-mode reader or paste the code.</p>
			<button className={action} disabled={busy || !!pending} type="submit">Preview ticket</button>
		</form>
		<section className={card} aria-label="Admission result">
			<h2 className="m-0 text-lg">Admissions</h2>
			{error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
			{notice && <p role="status" className="rounded-lg bg-[#e6f4ef] p-3 text-sm text-[#125f55]">{notice}</p>}
			{pickup.length > 0 && <div className="rounded-lg bg-[#e6f4ef] p-3 text-sm text-[#125f55]">
				<h3 className="m-0 text-sm">Concessions for pickup</h3>
				<ul className="mb-0">{pickup.map(item => <li key={item.name}>{item.quantity} × {item.name}</li>)}</ul>
			</div>}
			{busy && <p role="status" className="text-sm">Working...</p>}
			{!scan && !error && !notice && !busy && <p className="text-sm text-[#4c576a]">Preview a QR code to see the available admissions.</p>}
			{scan && <p role="status" className="font-semibold">{messages[scan.preview.result] ?? scan.preview.result}</p>}
			{rights && <dl className="grid grid-cols-2 gap-3 text-sm [&_dd]:ml-0 [&_dd]:mt-1 [&_dd]:text-lg [&_dd]:font-semibold">
				<div><dt>Purchased</dt><dd>{rights.purchasedCount}</dd></div>
				<div><dt>Checked in</dt><dd>{rights.admittedCount}</dd></div>
				<div><dt>Remaining</dt><dd>{rights.remainingAdmissions}</dd></div>
				{rights.refundedCount > 0 && <div><dt>Refunded</dt><dd>{rights.refundedCount}</dd></div>}
				{rights.blockedCount > 0 && <div><dt>Blocked</dt><dd>{rights.blockedCount}</dd></div>}
			</dl>}
			{rights && canConfirm && <form onSubmit={confirm}>
				<label className="my-3 block text-sm font-semibold" htmlFor="staff-count">People entering now</label>
				<input id="staff-count" className={input} type="number" min={1} max={rights.remainingAdmissions}
					step={1} required value={count} disabled={busy || !!pending} onChange={event => setCount(event.target.value)} />
				<button type="submit" className={action + " mt-3"} disabled={busy}>
					{pending ? "Retry confirmation" : "Confirm admission"}
				</button>
			</form>}
		</section>
	</div>;
}

export default function StaffCheckIn({ overview = false }: { overview?: boolean }) {
	const [params, setParams] = useSearchParams();
	const [data, setData] = useState<StaffDashboard | null>(null);
	const [failed, setFailed] = useState(false);
	const [attempt, setAttempt] = useState(0);
	const selected = data?.showtimes.find(showtime => showtime.id === params.get("showtime"));
	const [editing, setEditing] = useState(false);
	const [showtimeLocked, lockShowtime] = useState(false);

	useEffect(() => {
		const controller = new AbortController();
		getStaffDashboard(controller.signal).then(value => {
			if (!controller.signal.aborted) setData(value);
		}).catch(() => { if (!controller.signal.aborted) setFailed(true); });
		return () => controller.abort();
	}, [attempt]);

	return <main className="mx-auto max-w-[1350px] p-4 sm:p-8">
		<h1 className="mt-0 mb-2 text-3xl font-semibold">{overview ? "Staff overview" : "Ticket check-in"}</h1>
		{data?.cinema && <p className="mt-0 mb-6 text-sm text-[#4c576a]">{data.cinema} · Vietnam time</p>}
		{failed && <div role="alert" className={card}><p>Showtimes could not be loaded.</p>
			<button className={action} onClick={() => { setFailed(false); setAttempt(value => value + 1); }}>Try again</button></div>}
		{!failed && !data && <p role="status">Loading showtimes...</p>}
		{data && !data.cinema && <p className={card}>Ask an administrator to assign your cinema before checking in tickets.</p>}
		{data?.cinema && !data.showtimes.length && <p className={card}>No open or upcoming showtimes in the next 24 hours.</p>}
		{overview && !!data?.showtimes.length && <section className={card}>
			<h2 className="mt-0 text-lg">Showtimes</h2>
			<ul className="m-0 list-none divide-y divide-solid divide-[#e2e7ee] p-0">
				{data.showtimes.map(showtime => <li key={showtime.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
					<div><strong>{showtime.movie}</strong><p className="my-1 text-sm text-[#4c576a]">{showtime.hall} · {format(showtime.startsAt)}</p></div>
					<Link className={action} to={"/staff/checkin?showtime=" + showtime.id}>Check in</Link>
				</li>)}
			</ul>
		</section>}
		{!overview && !!data?.showtimes.length && <section className={card + " mb-5"}>
			{selected && !editing ? <div className="flex flex-wrap items-start justify-between gap-3">
				<div><h2 className="m-0 text-lg">{selected.movie}</h2>
					<p className="my-2 text-sm">{selected.hall} · {format(selected.startsAt)}</p>
					<p className="my-0 text-sm text-[#4c576a]">Check-in window {format(selected.opensAt)} to {format(selected.closesAt)}</p>
				</div>
				<button className={action} disabled={showtimeLocked} onClick={() => setEditing(true)}>Change showtime</button>
			</div> : <>
				<label className="mb-2 block text-sm font-semibold" htmlFor="staff-showtime">Showtime</label>
				<select disabled={showtimeLocked} id="staff-showtime" className={input} value={selected?.id ?? ""} onChange={event => {
					setParams({ showtime: event.target.value }, { replace: true });
					setEditing(false);
				}}>
					<option value="" disabled>Select a showtime</option>
					{data.showtimes.map(showtime => <option key={showtime.id} value={showtime.id}>
						{showtime.movie} · {showtime.hall} · {format(showtime.startsAt)}
					</option>)}
				</select>
				{editing && <button className={action + " mt-3"} onClick={() => setEditing(false)}>Keep current showtime</button>}
			</>}
		</section>}
		{!overview && selected && <AdmissionForm key={selected.id} selected={selected} lockShowtime={lockShowtime} />}
	</main>;
}
