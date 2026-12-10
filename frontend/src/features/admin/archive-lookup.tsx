import { useRef, useState } from "react";
import { bookingMutation, bookingRequest } from "../../api/seat-holds-api";
import { vietnamTime } from "../../api/showtimes-api";

type ArchiveIndex = { bookingId: string; state: "PRIMARY" | "COPIED" | "VERIFIED" | "ARCHIVED" };
type Retrieval = { id: string; requestedAt: string; dueAt: string; fulfilledAt: string | null };

export default function ArchiveLookup() {
	const [reference, setReference] = useState("");
	const [result, setResult] = useState<ArchiveIndex>();
	const [request, setRequest] = useState<Retrieval>();
	const [error, setError] = useState("");
	const [busy, setBusy] = useState(false);
	const requestKey = useRef<string | null>(null);
	const control = "min-h-11 rounded-lg border border-solid border-[#cbd5e1] px-3 text-sm";

	async function lookup() {
		setResult(undefined);
		setBusy(true);
		setError("");
		try {
			setResult(await bookingRequest<ArchiveIndex>(`admin/bookings/${encodeURIComponent(reference)}/archive-index`));
		} catch (failure) {
			setError(failure instanceof Error ? failure.message : "Booking lookup unavailable.");
		} finally {
			setBusy(false);
		}
	}

	async function retrieve(bookingId: string) {
		setBusy(true);
		setError("");
		requestKey.current ??= crypto.randomUUID();
		try {
			setRequest(await bookingMutation<Retrieval>(`admin/bookings/${bookingId}/archive-retrieval`, {}, requestKey.current));
		} catch (failure) {
			setError(failure instanceof Error ? failure.message : "Could not request archive details. Try again.");
		} finally {
			setBusy(false);
		}
	}

	return <section className="mb-6 rounded-xl border border-solid border-[#e2e8f0] bg-white p-4" aria-labelledby="archive-search-title">
		<h2 className="mt-0 text-lg font-semibold" id="archive-search-title">Find Booking archive</h2>
		<form className="flex flex-wrap items-end gap-3" onSubmit={event => { event.preventDefault(); void lookup(); }}>
			<label className="grid min-w-0 flex-1 gap-1 text-sm">
				Booking reference
				<input className={control} value={reference} disabled={busy} required
					pattern="[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}" maxLength={36}
					onChange={event => {
						setReference(event.target.value);
						setResult(undefined);
						setRequest(undefined);
						setError("");
						requestKey.current = null;
					}} />
			</label>
			<button className={control} disabled={busy}>Find archive</button>
		</form>
		{result && <p role="status">Archive status: {result.state}</p>}
		{error && <p role="alert">{error}</p>}
		{request && <p role="status" className="break-all">Request {request.id} ·
			{" "}{request.fulfilledAt ? `Fulfilled ${vietnamTime(request.fulfilledAt)}` : `Due ${vietnamTime(request.dueAt)} Vietnam time`}</p>}
		{result && (result.state === "VERIFIED" || result.state === "ARCHIVED") &&
			<button className={control} type="button" disabled={busy} onClick={() => void retrieve(result.bookingId)}>
				{request ? "Refresh request" : "Request archive details"}
			</button>}
	</section>;
}
