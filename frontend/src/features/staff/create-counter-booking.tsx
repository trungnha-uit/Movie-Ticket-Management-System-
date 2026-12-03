import { useEffect, useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { BookingError } from "../../api/seat-holds-api";
import { counterHold, counterSeats, type Buyer, type CounterSeatMap, type CounterSelection } from "../../api/counter-sales-api";
import { getStaffDashboard, type StaffDashboard } from "../../api/staff-check-in";
import { counterMoney, counterTime, field, panel, primary, secondary } from "./counter-styles";

function SaleForm({ showtime }: { showtime: string }) {
	const navigate = useNavigate();
	const [map, setMap] = useState<CounterSeatMap>();
	const [buyer, setBuyer] = useState({ name: "", contact: "" });
	const [method, setMethod] = useState<Buyer["method"]>("CASH");
	const [selected, setSelected] = useState<string[]>([]);
	const [revision, reload] = useState(0);
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState("");
	const [pending, setPending] = useState<{ input: CounterSelection; key: string }>();
	useEffect(() => {
		const controller = new AbortController();
		counterSeats(showtime, controller.signal).then(value => {
			if (!controller.signal.aborted) setMap(value);
		}).catch(failure => {
			if (!controller.signal.aborted) setError(failure.message);
		});
		return () => controller.abort();
	}, [showtime, revision]);

	function refresh() {
		setMap(undefined);
		setError("");
		setSelected([]);
		reload(value => value + 1);
	}

	async function hold(event: FormEvent) {
		event.preventDefault();
		if (busy || selected.length === 0) return;
		const operation = pending ?? { key: crypto.randomUUID(), input: { showtimeId: showtime, seatIds: selected,
			buyer: { name: buyer.name.trim(), contact: buyer.contact.trim() }, method } };
		setBusy(true);
		setError("");
		setPending(operation);
		try {
			const result = await counterHold(operation.input, operation.key);
			navigate("/staff/bookings?booking=" + result.hold.id);
		} catch (failure) {
			if (failure instanceof BookingError && [400, 409].includes(failure.status)) {
				setPending(undefined);
				setMap(undefined);
				setSelected([]);
				reload(value => value + 1);
			}
			setError(failure instanceof Error ? failure.message : "The Booking could not be saved.");
		} finally {
			setBusy(false);
		}
	}

	if (!map) return <div className={panel}>
		{error ? <><p role="alert">{error}</p><button className={secondary} onClick={refresh}>Reload seats</button></>
			: <p role="status">Loading seats...</p>}
	</div>;
	return <form onSubmit={hold} className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_minmax(0,360px)]">
		<section className={panel}>
			<div className="flex flex-wrap items-center justify-between gap-3">
				<h2 className="m-0 text-lg">Choose seats</h2>
				<button type="button" className={secondary} disabled={!!pending} onClick={refresh}>Reload seats</button>
			</div>
			<p className="text-sm text-[#4c576a]">Select seats for the people present. Use a separate Booking above {map.maxSeats} seats.</p>
			<div className="flex flex-wrap gap-2" aria-label="Physical seats">
				{[...map.seats].sort((a, b) => a.row.localeCompare(b.row) || a.column - b.column).map(seat => {
					const chosen = selected.includes(seat.id);
					return <button type="button" key={seat.id} aria-pressed={chosen} title={seat.state}
						disabled={!!pending || seat.state !== "AVAILABLE" || (!chosen && selected.length >= map.maxSeats)}
						onClick={() => setSelected(previous => chosen ? previous.filter(id => id !== seat.id) : [...previous, seat.id])}
						className={(chosen ? primary : secondary) + " min-w-11 px-2"}>{seat.code}</button>;
				})}
			</div>
			<p role="status" className="mb-0 text-sm">{selected.length} selected · {counterMoney(Number(map.price) * selected.length, map.currency)}</p>
		</section>
		<section className={panel}>
			<h2 className="mt-0 text-lg">Walk-in buyer</h2>
			<label htmlFor="counter-buyer" className="mb-2 block text-sm font-semibold">Buyer name</label>
			<input id="counter-buyer" className={field} value={buyer.name} required disabled={!!pending}
				onChange={event => setBuyer({ ...buyer, name: event.target.value })} />
			<label htmlFor="counter-contact" className="mb-2 mt-4 block text-sm font-semibold">Phone or email</label>
			<input id="counter-contact" className={field} value={buyer.contact} required disabled={!!pending}
				onChange={event => setBuyer({ ...buyer, contact: event.target.value })} />
			<label htmlFor="counter-method" className="mb-2 mt-4 block text-sm font-semibold">Payment method</label>
			<select id="counter-method" className={field} value={method} disabled={!!pending}
				onChange={event => setMethod(event.target.value === "BANK_TRANSFER" ? "BANK_TRANSFER" : "CASH")}>
				<option value="CASH">Cash</option>
				<option value="BANK_TRANSFER" disabled={!map.bankTransferAvailable}>Bank transfer</option>
			</select>
			{error && <p role="alert" className="text-sm text-red-800">{error}</p>}
			{pending && !busy && <p className="text-sm">Retry this hold or check Sales for a saved Booking.</p>}
			<button type="submit" className={primary + " mt-4"} disabled={busy || !selected.length} aria-busy={busy}>
				{busy ? "Saving hold..." : pending ? "Retry hold" : "Hold selected seats"}
			</button>
		</section>
	</form>;
}

export default function CreateCounterBooking() {
	const [dashboard, setDashboard] = useState<StaffDashboard>();
	const [showtime, setShowtime] = useState("");
	const [error, setError] = useState("");
	const [attempt, reload] = useState(0);
	useEffect(() => {
		const controller = new AbortController();
		getStaffDashboard(controller.signal).then(value => {
			if (!controller.signal.aborted) setDashboard(value);
		}).catch(failure => {
			if (!controller.signal.aborted) setError(failure.message);
		});
		return () => controller.abort();
	}, [attempt]);
	const now = Date.parse(dashboard?.serverTime ?? "");
	const eligible = dashboard?.showtimes.filter(show =>
		Date.parse(show.opensAt) <= now && now <= Date.parse(show.closesAt)) ?? [];
	return <main className="mx-auto max-w-[1350px] space-y-5 p-4 sm:p-8">
		<h1 className="m-0 text-3xl font-semibold">Create counter Booking</h1>
		{dashboard?.cinema && <p className="text-sm text-[#4c576a]">{dashboard.cinema} ? Vietnam time</p>}
		{error && <p role="alert" className="text-red-800">{error}</p>}
		{!dashboard && !error && <p role="status">Loading showtimes...</p>}
		{dashboard && !dashboard.cinema && <p>Ask an administrator to assign your Cinema.</p>}
		{(dashboard?.cinema || error) && <div className={panel}>
			<label htmlFor="counter-showtime" className="mb-2 block text-sm font-semibold">Showtime open for sale</label>
			<select id="counter-showtime" className={field} value={showtime} onChange={event => setShowtime(event.target.value)}>
				<option value="">Select a Showtime</option>
				{eligible.map(show => <option key={show.id} value={show.id}>{show.movie} · {show.hall} · {counterTime(show.startsAt)}</option>)}
			</select>
			{dashboard && !eligible.length && <p>No Showtime is currently within its Cinema check-in window.</p>}
			<button type="button" className={secondary + " mt-3"} onClick={() => { setShowtime(""); setError(""); reload(value => value + 1); }}>Reload showtimes</button>
		</div>}
		{showtime && <SaleForm key={showtime} showtime={showtime} />}
		<Link className={secondary} to="/staff/bookings">View sales</Link>
	</main>;
}
