import { useEffect, useRef, useState } from "react";
import { Link, useOutletContext, useSearchParams } from "react-router-dom";
import { QRCodeSVG } from "qrcode.react";
import {
	collectCash, counterAdmission, counterSale, counterSales, counterTicket, exportCounterTicket,
	latestTransfer, refreshTransfer, releaseCounterHold, startTransfer,
	type CounterSale, type CounterTicket,
} from "../../api/counter-sales-api";
import type { PaymentAttempt } from "../../api/payments-api";
import { counterMoney, counterTime, panel, primary, secondary } from "./counter-styles";
import PurchaseStatus from "./purchase-status";

type Operation = "cash" | "transfer" | "admission";

function PrintedTicket({ ticket, print, busy }: { ticket: CounterTicket; print: () => void; busy: boolean }) {
	const details = ticket.details;
	return <article className={panel + " max-w-[600px] print:mx-auto print:bg-white"} aria-label="Counter Ticket">
		<div className="flex flex-wrap items-start justify-between gap-3 border-0 border-b border-solid border-[#e2e7ee] pb-4">
			<div><p className="mt-0 font-semibold text-[#11766c]">Vãng lai</p>
				<h2 className="m-0 text-2xl">{details.movie}</h2>
				<p className="mb-0 text-sm">{details.cinema} · {details.hall}</p>
			</div>
			<button type="button" className={secondary + " print:hidden"} onClick={print} disabled={busy || !ticket.qrToken}>
				Print ticket
			</button>
		</div>
		<div className="grid gap-4 pt-4 sm:grid-cols-[minmax(0,1fr)_160px]">
			<dl className="my-0 space-y-2 text-sm [&_dd]:ml-0 [&_dd]:break-words [&_dd]:font-semibold">
				<div><dt>Showtime (Vietnam time)</dt><dd>{counterTime(details.showtime.starts_at)}</dd></div>
				<div><dt>Seats ({details.seats.length})</dt><dd>{details.seats.join(", ")}</dd></div>
				<div><dt>Buyer</dt><dd>{ticket.buyerName}</dd></div>
				{details.buyer_contact && <div><dt>Contact</dt><dd>{details.buyer_contact}</dd></div>}
				<div><dt>Total paid</dt><dd>{counterMoney(details.price, details.currency)}</dd></div>
				<div><dt>Ticket</dt><dd>{ticket.id}</dd></div>
				<div><dt>Booking</dt><dd>{ticket.bookingId}</dd></div>
			</dl>
			{ticket.qrToken ? <QRCodeSVG title="Counter Ticket QR" value={ticket.qrToken} size={150} marginSize={3} />
				: <p role="alert" className="text-sm text-red-800">QR unavailable. Reload the Ticket before printing.</p>}
		</div>
	</article>;
}

function SaleDetails({ id }: { id: string }) {
	const staffId = useOutletContext<string>();
	const [sale, setSale] = useState<CounterSale>();
	const [ticket, setTicket] = useState<CounterTicket>();
	const [attempt, setAttempt] = useState<PaymentAttempt | null>(null);
	const [loading, setLoading] = useState(true);
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState("");
	const [notice, setNotice] = useState("");
	const [reload, setReload] = useState(0);
	const [acknowledged, setAcknowledged] = useState(false);
	const keys = useRef<Partial<Record<Operation, string>>>({});
	const storage = (action: Operation) => "counter-operation:" + staffId + ":" + id + ":" + action;

	function requestKey(action: Operation) {
		let key = keys.current[action];
		try { key ??= sessionStorage.getItem(storage(action)) ?? undefined; } catch { /* In-memory retry. */ }
		key ??= crypto.randomUUID();
		keys.current[action] = key;
		try { sessionStorage.setItem(storage(action), key); } catch { /* In-memory retry. */ }
		return key;
	}

	function finish(action: Operation) {
		delete keys.current[action];
		try { sessionStorage.removeItem(storage(action)); } catch { /* Server receipt remains authoritative. */ }
	}

	useEffect(() => {
		let cancelled = false;
		counterSale(id).then(async value => {
			if (cancelled) return;
			setSale(value);
			if (value.hold.status === "CONFIRMED") {
				const result = await counterTicket(id);
				if (!cancelled) setTicket(result);
			} else if (value.buyer.method === "BANK_TRANSFER") {
				const result = await latestTransfer(id);
				if (!cancelled) setAttempt(result.attempt);
			}
		}).catch(failure => {
			if (!cancelled) {
				setError(failure.message);
				setTicket(undefined);
			}
		})
			.finally(() => { if (!cancelled) setLoading(false); });
		return () => { cancelled = true; };
	}, [id, reload]);

	async function run(action: Operation | "refresh" | "end") {
		if (busy) return;
		setBusy(true);
		setError("");
		setNotice("");
		try {
			switch (action) {
				case "cash":
					await collectCash(id, requestKey(action));
					finish(action);
					setNotice("Cash receipt recorded.");
					break;
				case "transfer":
					setAttempt(await startTransfer(id, requestKey(action)));
					finish(action);
					break;
				case "refresh":
					setAttempt((await refreshTransfer(id)).attempt);
					break;
				case "admission": {
					const receipt = await counterAdmission(id, requestKey(action));
					finish(action);
					if (receipt.result === "ACCEPTED") setNotice(receipt.admittedCount + " people checked in.");
					else if (receipt.result === "CHECK_IN_TOO_LATE") setError("The Cinema check-in window has closed.");
					else if (receipt.result === "CHECK_IN_TOO_EARLY") setError("The Cinema check-in window has not opened.");
					else if (receipt.result === "FULLY_USED") setError("This group has already checked in.");
					else setError("Check-in was declined. Verify the selected Booking.");
					break;
				}
				case "end":
					await releaseCounterHold(id);
					setNotice("The unpaid hold has ended.");
					break;
			}
			setReload(value => value + 1);
		} catch (failure) {
			setError(failure instanceof Error ? failure.message : "The operation could not be completed.");
			setReload(value => value + 1);
		} finally {
			setBusy(false);
		}
	}

	async function print() {
		if (busy) return;
		setBusy(true);
		setError("");
		try {
			const current = await exportCounterTicket(id);
			if (!current.qrToken) throw new Error("QR unavailable. Reload the Ticket before printing.");
			window.print();
		} catch (failure) {
			setTicket(undefined);
			setError(failure instanceof Error ? failure.message : "The Ticket could not be printed.");
		} finally {
			setBusy(false);
		}
	}

	const hold = sale?.hold;
	const payable = hold?.status === "HELD" && Date.parse(hold.deadline) > Date.parse(sale?.serverTime ?? "");
	const unresolved = !!attempt && ["CREATED", "PENDING", "UNKNOWN", "SUCCESS"].includes(attempt.status);
	const transfer = sale?.buyer.method === "BANK_TRANSFER";
	return <>
		<section className={panel + " space-y-3 print:hidden"} aria-label="Counter Booking details">
			{loading && <p role="status">Loading Booking...</p>}
			{error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
			{notice && <p role="status" className="rounded-lg bg-[#e6f4ef] p-3 text-sm text-[#125f55]">{notice}</p>}
			{sale && hold && <>
				<h2 className="m-0 text-xl">{sale.buyer.name}</h2>
				<p className="break-all text-sm">{hold.id}</p>
				<p className="font-semibold">{hold.seatIds.length} seats · {counterMoney(hold.total, hold.currency)} · {hold.status}</p>
				{hold.status === "HELD" && <p className="text-sm">Hold expires {counterTime(hold.deadline)} Vietnam time.</p>}
				{payable && !transfer && <div className="flex flex-wrap items-center gap-3">
					<label className="flex min-h-11 items-center gap-2 text-sm">
						<input type="checkbox" checked={acknowledged} onChange={event => setAcknowledged(event.target.checked)} disabled={busy} />
						Full cash amount collected
					</label>
					<button className={primary} disabled={busy || !acknowledged} onClick={() => run("cash")}>Confirm cash payment</button>
				</div>}
				{transfer && hold.status !== "CONFIRMED" && <div className="space-y-3">
					{attempt && <p role="status">Transfer {attempt.status}{attempt.provider === "FAKE" ? " (test provider)" : ""}</p>}
					{unresolved && attempt?.checkout?.qrUrl && <img src={attempt.checkout.qrUrl} alt="Bank transfer payment QR" className="block h-44 w-44 object-contain" />}
					{unresolved && attempt?.checkout?.qrPayload && !attempt.checkout.qrUrl &&
						<QRCodeSVG value={attempt.checkout.qrPayload} title="Payment transfer QR" size={160} />}
					<div className="flex flex-wrap gap-2">
						{payable && !unresolved && <button className={primary} disabled={busy} onClick={() => run("transfer")}>
							{attempt ? "Retry bank transfer" : "Start bank transfer"}
						</button>}
						{attempt && <button className={secondary} disabled={busy} onClick={() => run("refresh")}>Check transfer status</button>}
					</div>
				</div>}
				{hold.status === "HELD" && !unresolved && !acknowledged &&
					<button className={secondary} disabled={busy} onClick={() => run("end")}>End unpaid hold</button>}
				{ticket && <div className="flex flex-wrap items-center gap-3">
					<p className="text-sm">{ticket.admittedCount} of {hold.seatIds.length} checked in</p>
					{ticket.admittedCount < hold.seatIds.length && <button className={primary} disabled={busy}
						onClick={() => run("admission")}>Confirm entire group entry</button>}
				</div>}
			</>}
			<button className={secondary} disabled={busy || loading} onClick={() => { setError(""); setLoading(true); setReload(value => value + 1); }}>
				Reload Booking
			</button>
		</section>
		{ticket && <PrintedTicket ticket={ticket} print={print} busy={busy} />}
	</>;
}

function SaleList({ page, follow }: { page: number; follow: (next: number) => void }) {
	const [response, setResponse] = useState<{ items: CounterSale[]; hasMore: boolean }>();
	const [error, setError] = useState("");
	const [reload, setReload] = useState(0);
	useEffect(() => {
		const controller = new AbortController();
		counterSales(page, controller.signal).then(value => {
			if (!controller.signal.aborted) setResponse(value);
		}).catch(failure => {
			if (!controller.signal.aborted) setError(failure.message);
		});
		return () => controller.abort();
	}, [page, reload]);
	if (!response) return <div className={panel}>{error ? <>
		<p role="alert">{error}</p>
		<button className={secondary} onClick={() => { setError(""); setReload(value => value + 1); }}>Reload sales</button>
	</> : <p role="status">Loading sales...</p>}</div>;

	return <section className={panel} aria-label="Sales in assigned Cinema">
		{!response.items.length && <p>No sales found.</p>}
		<ul className="m-0 list-none divide-y divide-solid divide-[#e2e7ee] p-0">
			{response.items.map(({ hold, buyer }) => <li key={hold.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
				<div><strong>{buyer.name}</strong>
					<p className="my-1 text-sm text-[#4c576a]">{hold.seatIds.length} seats · {counterMoney(hold.total, hold.currency)} · {hold.status}</p></div>
				<Link className={secondary} to={"/staff/bookings?booking=" + hold.id}>View Booking</Link>
			</li>)}
		</ul>
		{(page > 0 || response.hasMore) && <div className="mt-3 flex flex-wrap items-center gap-3">
			<button className={secondary} disabled={page === 0} onClick={() => follow(page - 1)}>Previous</button>
			<span>Page {page + 1}</span>
			<button className={secondary} disabled={!response.hasMore} onClick={() => follow(page + 1)}>Next</button>
		</div>}
	</section>;
}

export default function CounterBookings() {
	const [params, setParams] = useSearchParams();
	const id = params.get("booking");
	const requestedPage = Number(params.get("page") || "0");
	const page = Number.isInteger(requestedPage) && requestedPage >= 0 && requestedPage <= 2147483647 ? requestedPage : 0;
	return <main className="mx-auto max-w-[1350px] space-y-5 p-4 sm:p-8 print:p-0">
		<div className="flex flex-wrap items-center justify-between gap-3 print:hidden">
			<h1 className="m-0 text-3xl font-semibold">{id ? "Counter Booking" : "Counter sales"}</h1>
			{ id ? <Link className={secondary} to="/staff/bookings">Back to sales</Link>
				: <Link className={primary} to="/staff/create-booking">New counter Booking</Link>}
		</div>
		{id ? <SaleDetails id={id} key={id} />
			: <><PurchaseStatus /><SaleList key={page} page={page} follow={next => setParams({ page: String(next) })} /></>}
	</main>;
}
