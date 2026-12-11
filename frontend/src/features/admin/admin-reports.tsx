import ReportExport from "./report-export";
import { CloseMonth, SnapshotList } from "./report-close";
import ProfitReport from "./profit-report";
import { reportPanel, reportAction, reportField, reportMoney, reportTime } from "./report-styles";
import { useEffect, useState, type FormEvent } from "react";
import { useAdminDataStore } from "./admin-data";
import { AdminAccessError } from "../../api/admin-api";
import { readReport, readVersionedReport, type ReportOptions, type ReportVersion, type Revenue } from "../../api/reports-api";

const methods: Record<string, string> = { ALL: "All methods", CASH: "Cash", BANK_TRANSFER: "Bank transfer", CARD: "Card", FAKE: "Fake payment" };

function RevenueReport({ options }: { options: ReportOptions }) {
	const store = useAdminDataStore();
	const [report, setReport] = useState<Revenue & ReportVersion>();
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
		try { setReport(await readVersionedReport<Revenue>("/revenue?" + filters)); }
		catch (failure) {
			if (failure instanceof AdminAccessError) store.deny(failure);
			else setError(failure instanceof Error ? failure.message : "The report could not be loaded.");
		} finally { setBusy(false); }
	}

	if (!options.firstOpening && !options.testPayments) return <p role="status" className={reportPanel}>Configure the documented opening date of the first Cinema to run this report.</p>;
	const earliest = options.testPayments ? undefined : options.firstOpening ?? undefined;
	const monthStart = options.today.slice(0, 7) + "-01";
	const reportMonth = report?.filters.from.slice(0, 7) ?? "";
	const reportMonthFirst = reportMonth + "-01";
	const monthLast = reportMonth ? new Date(Date.UTC(Number(reportMonth.slice(0, 4)), Number(reportMonth.slice(5)), 0)).toISOString().slice(0, 10) : "";
	const canClose = report && options.firstOpening && report.filters.cinemaId && report.filters.method === "ALL"
		&& !report.filters.includeTestPayments && !report.snapshots.length
		&& monthLast < monthStart && report.filters.through === monthLast
		&& report.filters.from === (options.firstOpening > reportMonthFirst ? options.firstOpening : reportMonthFirst);
	const selectedCinemas = report?.filters.cinemaId ? [report.filters.cinemaId] : options.cinemas.map(item => item.id);
	const lastReportMonth = report?.filters.through.slice(0, 7) ?? "";
	const snapshotMonths = report?.snapshots.filter(item => item.month.slice(0, 7) === reportMonth) ?? [];
	const closedSingleMonth = !!reportMonth && reportMonth === lastReportMonth && selectedCinemas.length > 0
		&& selectedCinemas.every(id => snapshotMonths.some(snapshot => snapshot.cinemaId === id));
	async function refreshRevenue(result: Revenue) {
		const { from, through, cinemaId, method } = result.filters;
		const filters = new URLSearchParams({ from, through, method });
		if (cinemaId) filters.set("cinemaId", cinemaId);
		setReport(await readVersionedReport<Revenue>("/revenue?" + filters));
	}
	return <section aria-labelledby="revenue-title" className="space-y-4">
		<div className={reportPanel}>
			<h2 id="revenue-title" className="mt-0 text-lg">Revenue</h2>
			<p className="text-sm">{options.testPayments ? "Local development · verified payments and refunds" : "Verified live collections and refunds."}</p>
			<form onSubmit={search} className="grid items-end gap-3 sm:grid-cols-2 xl:flex">
				<label className="grid gap-1 text-sm">From<input name="from" type="date" required min={earliest}
					max={options.today} defaultValue={earliest && monthStart < earliest ? earliest : monthStart} className={reportField} /></label>
				<label className="grid gap-1 text-sm">Through<input name="through" type="date" required min={earliest}
					max={options.today} defaultValue={options.today} className={reportField} /></label>
				<label className="grid min-w-0 gap-1 text-sm">Cinema<select name="cinemaId" className={reportField}><option value="">All Cinemas</option>
					{options.cinemas.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select></label>
				<label className="grid gap-1 text-sm">Payment method<select name="method" className={reportField}>
					{options.methods.map(method => <option key={method} value={method}>{methods[method]}</option>)}</select></label>
				<button className={reportAction} disabled={busy}>Run report</button>
			</form>
			<p className="mb-0 text-xs text-[#4c576a]">Vietnam time{options.firstOpening && ` · First Cinema opening ${options.firstOpening} (${options.openingSource})`}</p>
		</div>
		{busy && <p role="status">Loading revenue…</p>}
		{error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
		{report && <div className={reportPanel}>
			<p className="mt-0 text-sm">{report.filters.from} – {report.filters.through} · {report.filters.cinemaId ? cinemaName(report.filters.cinemaId) : "All Cinemas"} · {methods[report.filters.method]}</p>
			<p className="text-sm font-semibold">{report.filters.includeTestPayments ? "Local report · includes test payments" : closedSingleMonth ? "Closed period" : report.snapshots.length ? "Combined reporting view" : "Draft view"}</p>
			<ReportExport key={report.id} view={report} />
			{report.snapshots.length > 0 && <SnapshotList snapshots={report.snapshots} cinemaName={cinemaName} />}
			{canClose && report.filters.cinemaId && <CloseMonth key={reportMonth + report.filters.cinemaId}
				kind="BM22" month={reportMonth} cinemaId={report.filters.cinemaId} onClose={() => refreshRevenue(report)} />}
			<dl className="grid grid-cols-2 gap-3 lg:grid-cols-5">
				{Object.entries({ Collected: reportMoney(report.gross), Refunded: reportMoney(report.refunds),
					"Net revenue": reportMoney(report.net), "Paid bookings": report.paidOrders,
					"Average collection": reportMoney(report.average) }).map(([label, value]) =>
					<div key={label} className="rounded-lg bg-[#f5f6fa] p-3"><dt className="text-sm">{label}</dt><dd className="m-0 break-words font-semibold tabular-nums">{value}</dd></div>)}
			</dl>
			{!report.lines.length ? <p>No verified transactions for these filters.</p> : <div className="overflow-x-auto" tabIndex={0} role="region" aria-label="Revenue source details">
				<table className="w-full border-collapse text-left text-sm [&_td]:border-b [&_td]:border-[#edf0f4] [&_td]:p-2 [&_th]:p-2">
					<thead><tr>{["Posting date", "Cinema", "Method", "Original occurrence", "Verified", "Source", "Amount"].map(label => <th scope="col" key={label}>{label}</th>)}</tr></thead>
					<tbody>{report.lines.map(({ allocation, source, environment }) => <tr key={allocation.id}>
						<td>{allocation.effectiveOn}{allocation.adjustmentReason && <small className="block">{allocation.adjustmentReason} ({allocation.originalMonth.slice(0, 7)})</small>}</td>
						<td>{cinemaName(allocation.cinemaId)}</td><td>{methods[source.method]}{environment && environment !== "LIVE" && <small className="block">{environment}</small>}</td><td>{reportTime(source.occurredAt)}</td>
						<td>{reportTime(source.verifiedAt)}</td><td className="break-all">{source.evidenceId}<small className="block">Recorded {reportTime(allocation.recordedAt)}</small></td><td className="whitespace-nowrap">{reportMoney(allocation.amountVnd)}</td>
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
	const [kind, setKind] = useState<"Revenue" | "Profit">("Revenue");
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
		{options && <div role="group" aria-label="Report type" className="flex flex-wrap gap-2">
			{(["Revenue", "Profit"] as const).map(item => <button key={item} type="button" aria-pressed={kind === item}
				className={reportAction + (kind === item ? "" : " !bg-[#e8edf1] !text-[#243243]")}
				onClick={() => setKind(item)}>{item}</button>)}
			{kind === "Revenue" && <button type="button" className={reportAction + " !bg-[#e8edf1] !text-[#243243]"}
				onClick={() => setKind("Profit")}>Record profit inputs</button>}
		</div>}
		{options && kind === "Revenue" && <RevenueReport options={options} />}
		{options && kind === "Profit" && <ProfitReport options={options} />}
	</section>;
}
