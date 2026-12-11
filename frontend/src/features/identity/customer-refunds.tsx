import { useEffect, useRef, useState, type FormEvent } from "react";
import { myRefunds, optionsForRefund, refundDate, refundMoney, refundStatus, submitRefund,
	type RefundOptions, type RefundPage } from "../../api/refunds-api";
import { BookingError } from "../../api/seat-holds-api";

const button = "inline-flex min-h-11 cursor-pointer items-center rounded-md border border-solid border-[#d8c9b3] bg-[#fffdf9] px-4 text-sm font-semibold text-[#654526] disabled:cursor-not-allowed disabled:opacity-55";
const primary = button + " border-[#865525] bg-[#865525]! text-white!";

export function RefundDialog({ booking, done, close }: { booking: string; done: () => void; close: () => void }) {
	const dialog = useRef<HTMLDialogElement>(null);
	const [options,setOptions] = useState<RefundOptions>();
	const [seats,setSeats] = useState<string[]>([]);
	const [reason,setReason] = useState("");
	const [request,setRequest] = useState<{ key: string; seats: string[]; reason: string }>();
	const [busy,setBusy] = useState(false);
	const [error,setError] = useState("");
	const [reload,setReload] = useState(0);
	useEffect(() => {
		const element = dialog.current;
		element?.showModal();
		return () => element?.close();
	}, []);
	useEffect(() => {
		const controller = new AbortController();
		optionsForRefund(booking,controller.signal).then(value => {
			if (!controller.signal.aborted) setOptions(value);
		}).catch(failure => { if (!controller.signal.aborted) setError(failure.message); });
		return () => controller.abort();
	}, [booking,reload]);
	async function submit(event: FormEvent) {
		event.preventDefault();
		if (!seats.length || !reason.trim() || busy) return;
		const operation = request ?? { key: crypto.randomUUID(), seats, reason: reason.trim() };
		setRequest(operation);
		setBusy(true);
		setError("");
		try {
			await submitRefund(booking,operation.key,operation.seats,operation.reason);
			done();
		} catch (failure) {
			if (failure instanceof BookingError && [400,409].includes(failure.status)) {
				setRequest(undefined);
				setOptions(undefined);
				setSeats([]);
				setReload(value=>value+1);
			}
			setError(failure instanceof Error ? failure.message : "The refund request could not be saved.");
		} finally { setBusy(false); }
	}
	const concessionRefund = options?.concessionRefund ?? 0;
	const includesConcessions = concessionRefund > 0 && seats.length === options?.unrefundedSeats;
	const waitsForRefunds = concessionRefund > 0 && !!options && seats.length === options.seats.length
		&& options.seats.length < (options.unrefundedSeats ?? 0);
	const seatTotal = options?.seats.filter(seat=>seats.includes(seat.id)).reduce((sum,seat)=>sum+seat.amount,0) ?? 0;
	const total = seatTotal + (includesConcessions ? concessionRefund : 0);
	return <dialog ref={dialog} aria-labelledby="refund-dialog-title"
		onCancel={event=>{ event.preventDefault(); if (!busy) close(); }}
		className="max-h-[85dvh] w-[min(30rem,calc(100%-2rem))] overflow-auto rounded-xl border-0 bg-[#fffdf9] p-6 text-[#28221d] shadow-xl backdrop:bg-black/50">
		<form onSubmit={submit}>
			<h2 className="mt-0 text-xl" id="refund-dialog-title">Request a refund</h2>
			{error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
			{!options && !error && <p role="status">Loading refundable seats...</p>}
			{!options && error && <button type="button" className={button} onClick={()=>{ setError(""); setReload(value=>value+1); }}>Reload seats</button>}
			{options && <p className="text-sm">Request before {refundDate(options.cutoff)} Vietnam time.</p>}
			{options && !options.eligible && <p>This Booking currently has no seats eligible for a new refund request.</p>}
			{options?.eligible && <>
				<fieldset disabled={!!request} className="m-0 rounded-lg border border-solid border-[#e3d9ca] p-3">
					<legend>Seats to refund</legend>
					<div className="grid gap-2 sm:grid-cols-2">
						{options.seats.map(seat=><label key={seat.id} className="flex min-h-11 items-center gap-2 rounded-md bg-[#f4ede2] px-3 text-sm">
							<input type="checkbox" checked={seats.includes(seat.id)}
								onChange={()=>setSeats(previous=>previous.includes(seat.id)?previous.filter(id=>id!==seat.id):[...previous,seat.id])} />
							<span>{seat.label} · {refundMoney(seat.amount)}</span>
						</label>)}
					</div>
				</fieldset>
				<label className="mt-4 block text-sm font-semibold" htmlFor="refund-reason">Reason</label>
				<textarea id="refund-reason" disabled={!!request} value={reason} required onChange={event=>setReason(event.target.value)}
					className="mt-2 box-border min-h-24 w-full rounded-md border border-solid border-[#d8c9b3] p-3 text-base" />
				<p role="status" className="text-sm">Requested amount {refundMoney(total)}</p>
				{concessionRefund > 0 && <p className="text-sm">{waitsForRefunds
					? "Wait for ongoing refunds before requesting the last seats and concessions."
					: includesConcessions ? `Includes ${refundMoney(concessionRefund)} for concessions.` : "Concessions are refunded with the last unrefunded seats."}</p>}
				<p className="text-sm text-[#5d5142]">Selected seats become unavailable for check-in while the request is reviewed.</p>
			</>}
			<div className="mt-5 flex flex-wrap justify-end gap-2">
				<button type="button" className={button} disabled={busy} onClick={close}>Close</button>
				{options?.eligible && <button type="submit" className={primary} aria-busy={busy}
					disabled={busy||!seats.length||!reason.trim()||(!request&&waitsForRefunds)}>{busy?"Submitting...":request?"Retry request":"Submit request"}</button>}
			</div>
		</form>
	</dialog>;
}

function History() {
	const [data,setData]=useState<RefundPage>();
	const [error,setError]=useState("");
	const [page,setPage]=useState(0);
	const [reload,setReload]=useState(0);
	useEffect(()=>{
		const controller=new AbortController();
		myRefunds(page,controller.signal).then(value=>{ if(!controller.signal.aborted)setData(value); })
			.catch(failure=>{ if(!controller.signal.aborted)setError(failure.message); });
		return ()=>controller.abort();
	},[page,reload]);
	function refresh(next: number) {
		setPage(next); setError(""); setData(undefined); setReload(value=>value+1);
	}
	return <div className="mt-4" aria-label="Refund request history">
		{error && <p role="alert">{error}</p>}
		{!data && !error && <p role="status">Loading refund requests...</p>}
		{data && !data.items.length && <p>You have no refund requests on this page.</p>}
		<ul className="list-none p-0">
			{data?.items.map(item=><li key={item.id} className="my-2 rounded-lg border border-solid border-[#e3d9ca] p-3 text-sm">
				<strong>{refundStatus[item.status]}</strong>
				<p>{item.seatIds.length} seats · {refundMoney(item.amount,item.currency)}</p>
				<p className="break-all">Booking {item.bookingId}</p>
				<p className="wrap-anywhere">{item.reason}</p>
				{item.decisionReason && <p className="wrap-anywhere">Review: {item.decisionReason}</p>}
			</li>)}
		</ul>
		<div className="flex flex-wrap gap-2">
			<button type="button" className={button} onClick={()=>refresh(page)}>Refresh requests</button>
			{page>0 && <button type="button" className={button} onClick={()=>refresh(page-1)}>Previous</button>}
			{data?.hasMore && <button type="button" className={button} onClick={()=>refresh(page+1)}>Next</button>}
		</div>
	</div>;
}

export function RefundHistory({ highlight }: { highlight: boolean }) {
	const [open,setOpen]=useState(highlight);
	return <details open={open} className="mb-5 rounded-lg border border-solid border-[#e3d9ca] bg-[#fffdf9] p-4"
		onToggle={event=>setOpen(event.currentTarget.open)}>
		<summary className="cursor-pointer text-sm font-semibold">Refund requests</summary>
		{open && <History />}
	</details>;
}
