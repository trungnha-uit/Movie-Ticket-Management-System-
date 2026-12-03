import { useEffect, useState, type FormEvent } from "react";
import { adminRefunds, decideRefund, reconcileRefund, refundDate, refundMoney, refundStatus,
	type Refund, type RefundPage, type RefundStatus } from "../../api/refunds-api";
import { BookingError } from "../../api/seat-holds-api";

const action = "min-h-11 cursor-pointer rounded-lg border-0 bg-[#11766c] px-4 text-sm font-semibold text-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#11766c] disabled:cursor-not-allowed disabled:opacity-60";
const neutral = action.replace("bg-[#11766c]","bg-[#e8edf1]").replace("text-white","text-[#243243]");
const field = "box-border rounded-lg border border-solid border-[#bbc8d2] bg-white px-3 py-2 text-base text-[#243243] focus-visible:outline-2 focus-visible:outline-[#11766c]";

function Review({ refund, refresh }: { refund: Refund; refresh: (item: Refund) => void }) {
	const [reason,setReason]=useState("");
	const [error,setError]=useState("");
	const [busy,setBusy]=useState(false);
	const [pending,setPending]=useState<{ key: string; choice: "APPROVE" | "REJECT"; reason: string }>();
	async function save(event: FormEvent<HTMLFormElement>) {
		event.preventDefault();
		if (busy || !reason.trim()) return;
		const button=(event.nativeEvent as SubmitEvent).submitter as HTMLButtonElement | null;
		if (button?.value!=="APPROVE" && button?.value!=="REJECT") return;
		const operation=pending ?? { key: crypto.randomUUID(), choice:button.value, reason:reason.trim() };
		setPending(operation); setBusy(true); setError("");
		try {
			const result=await decideRefund(refund,operation.key,operation.choice,operation.reason);
			setPending(undefined);
			refresh(result);
		} catch (failure) {
			if (failure instanceof BookingError && [400,409].includes(failure.status)) setPending(undefined);
			setError(failure instanceof Error?failure.message:"The decision could not be saved.");
		} finally { setBusy(false); }
	}
	async function reconcile() {
		setBusy(true); setError("");
		try { refresh(await reconcileRefund(refund)); }
		catch (failure) { setError(failure instanceof Error?failure.message:"Provider status could not be checked."); }
		finally { setBusy(false); }
	}
	const pendingResult=["APPROVED","PROCESSING","UNCERTAIN"].includes(refund.status);
	return <article className="rounded-xl border border-solid border-[#dfe5eb] bg-white p-5" aria-label="Customer refund request">
		<div className="flex flex-wrap items-start justify-between gap-2">
			<div>
				<strong>{refundMoney(refund.amount,refund.currency)}</strong>
				<p className="mt-2 mb-0 text-sm text-[#4c576a]">{refund.seatIds.length} seats · {refundDate(refund.requestedAt)} Vietnam time</p>
			</div>
			<span className="rounded-lg bg-[#e5f3ef] px-3 py-2 text-sm font-semibold text-[#155e52]">{refundStatus[refund.status]}</span>
		</div>
		<dl className="text-sm [&_dd]:ml-0 [&_dd]:mb-3">
			<dt className="font-semibold">Booking</dt><dd className="break-all">{refund.bookingId}</dd>
			<dt className="font-semibold">Customer reason</dt><dd className="wrap-anywhere">{refund.reason}</dd>
			{refund.decisionReason && <><dt className="font-semibold">Review reason</dt><dd className="wrap-anywhere">{refund.decisionReason}</dd></>}
		</dl>
		{error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
		{refund.status==="PENDING_REVIEW" && <form onSubmit={save}>
			<label htmlFor={"review-"+refund.id} className="mb-2 block text-sm font-semibold">Decision reason</label>
			<textarea id={"review-"+refund.id} required value={reason} disabled={!!pending} onChange={event=>setReason(event.target.value)}
				className={field + " min-h-20 w-full"} />
			<div className="mt-2 flex flex-wrap gap-2">
				<button type="submit" value="APPROVE" className={action}
					disabled={busy||!reason.trim()||(!!pending&&pending.choice!=="APPROVE")}>Approve request</button>
				<button type="submit" value="REJECT" className={neutral}
					disabled={busy||!reason.trim()||(!!pending&&pending.choice!=="REJECT")}>Reject request</button>
			</div>
		</form>}
		{pendingResult && <button type="button" className={neutral} disabled={busy} onClick={reconcile}>Check provider status</button>}
		{busy && <p role="status" className="text-sm">Updating request...</p>}
	</article>;
}

export default function AdminRefunds() {
	const [status,setStatus]=useState<RefundStatus|"">("PENDING_REVIEW");
	const [page,setPage]=useState(0);
	const [reload,setReload]=useState(0);
	const [data,setData]=useState<RefundPage>();
	const [error,setError]=useState("");
	useEffect(()=>{
		const controller=new AbortController();
		adminRefunds(page,status,controller.signal).then(value=>{ if(!controller.signal.aborted)setData(value); })
			.catch(failure=>{ if(!controller.signal.aborted)setError(failure.message); });
		return ()=>controller.abort();
	},[page,status,reload]);
	function refresh() { setError(""); setData(undefined); setReload(value=>value+1); }
	function updateRequest(value: Refund) {
		setData(previous=>previous && {...previous,items:previous.items.map(record=>record.id===value.id?value:record)});
		if (status && status!==value.status) {
			setPage(0);
			setStatus("");
		}
	}
	return <section aria-labelledby="admin-refund-title" className="space-y-4">
		<h1 id="admin-refund-title" className="m-0 text-2xl font-semibold">Refund requests</h1>
		<div className="flex flex-wrap items-end gap-3">
			<label className="text-sm font-semibold">Status
				<select className={field + " ml-2 min-h-11"} value={status} onChange={event=>{
					setStatus(event.target.value as RefundStatus|""); setPage(0); refresh();
				}}>
					<option value="">All statuses</option>
					{Object.entries(refundStatus).map(([key,label])=><option value={key} key={key}>{label}</option>)}
				</select>
			</label>
			<button className={neutral} onClick={refresh}>Refresh requests</button>
		</div>
		{error && <p role="alert" className="text-red-800">{error}</p>}
		{!error && !data && <p role="status">Loading refund requests...</p>}
		{data && !data.items.length && <p>No refund requests match this view.</p>}
		{data?.items.map(item=><Review key={item.id} refund={item} refresh={updateRequest} />)}
		<div className="flex gap-2">
			{page>0 && <button className={neutral} onClick={()=>{setPage(page-1);refresh();}}>Previous</button>}
			{data?.hasMore && <button className={neutral} onClick={()=>{setPage(page+1);refresh();}}>Next</button>}
		</div>
	</section>;
}
