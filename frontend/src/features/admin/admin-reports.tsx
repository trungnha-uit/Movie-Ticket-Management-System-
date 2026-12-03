import { useEffect, useState, type FormEvent } from "react";
import { useAdminDataStore } from "./admin-data";
import { AdminAccessError } from "../../api/admin-api";
import { readReport, type ReportOptions, type Revenue } from "../../api/reports-api";

export const reportPanel = "min-w-0 rounded-xl border border-solid border-[#dfe5eb] bg-white p-4 sm:p-5";
export const reportAction = "min-h-11 cursor-pointer rounded-lg border-0 bg-[#11766c] px-4 text-sm font-semibold text-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#11766c] disabled:cursor-not-allowed disabled:opacity-60";
export const reportField = "box-border block min-h-11 w-full rounded-lg border border-solid border-[#bbc8d2] bg-white px-3 text-sm text-[#243243] focus-visible:outline-2 focus-visible:outline-[#11766c]";
export const reportMoney = (value: number) => new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND", maximumFractionDigits: 2 }).format(value);
export const reportTime = (value: string) => new Intl.DateTimeFormat("en-GB", { timeZone: "Asia/Ho_Chi_Minh", dateStyle: "medium", timeStyle: "short" }).format(new Date(value));
const methods: Record<string, string> = { ALL: "All methods", CASH: "Cash", BANK_TRANSFER: "Bank transfer", CARD: "Card" };

function RevenueReport({ options }: { options: ReportOptions }) {
	const store = useAdminDataStore();
	const [report, setReport] = useState<Revenue>();
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState("");
	const cinemaName = (id: string) => options.cinemas.find(item => item.id === id)?.name ?? id;

	async function search(event: FormEvent<HTMLFormElement>) {
		event.preventDefault();
		if (busy) return;
		const values = new FormData(event.currentTarget);
		const filters = new URLSearchParams();
		for (const [key, value] of values) if (value) filters.set(key, String(value));
		setBusy(true);
		setError("");
		setReport(undefined);
		try { setReport(await readReport<Revenue>("/revenue?" + filters)); }
		catch (failure) {
			if (failure instanceof AdminAccessError) store.deny(failure);
			else setError(failure instanceof Error ? failure.message : "The report could not be loaded.");
		} finally { setBusy(false); }
	}

	if (!options.firstOpening) return <p role="status" className={reportPanel}>Configure the documented opening date of the first Cinema to run this report.</p>;
	const monthStart = options.today.slice(0, 7) + "-01";
	return <section aria-labelledby="revenue-title" className="space-y-4">
		<div className={reportPanel}>
			<h2 id="revenue-title" className="mt-0 text-lg">Revenue</h2>
			<form onSubmit={search} className="grid items-end gap-3 sm:grid-cols-2 xl:flex">
				<label className="grid gap-1 text-sm">From<input name="from" type="date" required min={options.firstOpening}
					max={options.today} defaultValue={monthStart < options.firstOpening ? options.firstOpening : monthStart} className={reportField} /></label>
				<label className="grid gap-1 text-sm">Through<input name="through" type="date" required min={options.firstOpening}
					max={options.today} defaultValue={options.today} className={reportField} /></label>
				<label className="grid min-w-0 gap-1 text-sm">Cinema<select name="cinemaId" className={reportField}><option value="">All Cinemas</option>
					{options.cinemas.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select></label>
				<label className="grid gap-1 text-sm">Payment method<select name="method" className={reportField}>
					{options.methods.map(method => <option key={method} value={method}>{methods[method]}</option>)}</select></label>
				<button className={reportAction} disabled={busy}>Run report</button>
			</form>
			<p className="mb-0 text-xs text-[#4c576a]">Vietnam time · First Cinema opening {options.firstOpening} ({options.openingSource})</p>
		</div>
		{busy && <p role="status">Loading revenue…</p>}
		{error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
		{report && <div className={reportPanel}>
			<p className="mt-0 text-sm">{report.filters.from} – {report.filters.through} · {report.filters.cinemaId ? cinemaName(report.filters.cinemaId) : "All Cinemas"} · {methods[report.filters.method]}</p>
			<dl className="grid grid-cols-2 gap-3 lg:grid-cols-5">
				{Object.entries({ Collected: reportMoney(report.gross), Refunded: reportMoney(report.refunds),
					"Net revenue": reportMoney(report.net), "Paid bookings": report.paidOrders,
					"Average collection": reportMoney(report.average) }).map(([label, value]) =>
					<div key={label} className="rounded-lg bg-[#f5f6fa] p-3"><dt className="text-sm">{label}</dt><dd className="m-0 break-words font-semibold tabular-nums">{value}</dd></div>)}
			</dl>
			{!report.lines.length ? <p>No verified transactions for these filters.</p> : <div className="overflow-x-auto" tabIndex={0} role="region" aria-label="Revenue source details">
				<table className="w-full border-collapse text-left text-sm [&_td]:border-b [&_td]:border-[#edf0f4] [&_td]:p-2 [&_th]:p-2">
					<thead><tr>{["Posting date", "Cinema", "Method", "Original occurrence", "Verified", "Source", "Amount"].map(label => <th scope="col" key={label}>{label}</th>)}</tr></thead>
					<tbody>{report.lines.map(({ allocation, source }) => <tr key={allocation.id}>
						<td>{allocation.effectiveOn}{allocation.adjustmentReason && <small className="block">{allocation.adjustmentReason} ({allocation.originalMonth.slice(0, 7)})</small>}</td>
						<td>{cinemaName(allocation.cinemaId)}</td><td>{methods[source.method]}</td><td>{reportTime(source.occurredAt)}</td>
						<td>{reportTime(source.verifiedAt)}</td><td className="break-all">{source.evidenceId}</td><td className="whitespace-nowrap">{reportMoney(allocation.amountVnd)}</td>
					</tr>)}</tbody>
				</table>
			</div>}
		</div>}
	</section>;
}

export default function AdminReports() {
	const store = useAdminDataStore();
	const [options, setOptions] = useState<ReportOptions>();
	const [error, setError] = useState("");
	const [attempt, setAttempt] = useState(0);
	useEffect(() => {
		const controller = new AbortController();
		readReport<ReportOptions>("/options", controller.signal).then(setOptions).catch(failure => {
			if (controller.signal.aborted) return;
			if (failure instanceof AdminAccessError) store.deny(failure);
			else setError(failure instanceof Error ? failure.message : "Report options could not be loaded.");
		});
		return () => controller.abort();
	}, [store, attempt]);
	return <section className="min-w-0 space-y-4">
		<h1 className="m-0 text-2xl font-semibold">Reports</h1>
		{error && <div role="alert" className={reportPanel}><p>{error}</p><button className={reportAction} onClick={() => { setError(""); setAttempt(attempt + 1); }}>Try again</button></div>}
		{!error && !options && <p role="status">Loading report options…</p>}
		{options && <RevenueReport options={options} />}
	</section>;
}

