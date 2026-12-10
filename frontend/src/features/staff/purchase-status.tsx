import { useState } from "react";
import { staffPurchaseStatus, type StaffPurchaseStatus } from "../../api/counter-sales-api";
import { panel, secondary } from "./counter-styles";

export default function PurchaseStatus() {
	const [reference, setReference] = useState("");
	const [result, setResult] = useState<StaffPurchaseStatus>();
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState("");

	async function lookup() {
		setBusy(true);
		setError("");
		setResult(undefined);
		try {
			setResult(await staffPurchaseStatus(reference.trim()));
		} catch (failure) {
			setError(failure instanceof Error ? failure.message : "Lookup unavailable. Try again.");
		} finally {
			setBusy(false);
		}
	}

	return <section className={panel + " print:hidden"} aria-labelledby="staff-payment-lookup-title">
		<h2 id="staff-payment-lookup-title" className="mt-0 text-xl">Payment and Ticket lookup</h2>
		<form className="flex flex-wrap items-end gap-3" onSubmit={event => { event.preventDefault(); void lookup(); }}>
			<label className="grid min-w-0 flex-1 gap-1 text-sm">
				Booking reference
				<input className="min-h-11 rounded-lg border border-solid border-[#ccd5e1] bg-white px-3"
					value={reference} onChange={event => { setReference(event.target.value); setResult(undefined); setError(""); }}
					disabled={busy} required maxLength={36} pattern="[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"
					title="Enter the 36-character Booking reference." />
			</label>
			<button type="submit" className={secondary} disabled={busy}>Look up Booking</button>
		</form>
		{busy && <p role="status">Checking Booking…</p>}
		{error && <p role="alert">{error}</p>}
		{result && <div role="status">
			<p>{result.bookingStatus} · {result.collectionRecorded ? "Verified collection recorded" : "No verified collection recorded"}
				{" · "}{result.ticketIssued ? "Ticket issued" : "Ticket unavailable"}</p>
			{!result.ticketIssued && <p>Keep this reference and ask a supervisor to review the original payment before collecting again.</p>}
		</div>}
	</section>;
}
