import ReportExport from "./report-export";
import { CloseMonth, SnapshotList } from "./report-close";
import { useState, type FormEvent } from "react";
import { AdminAccessError, mutateAdmin } from "../../api/admin-api";
import { readReport, readVersionedReport, reportsPath, type Allocation, type ReportOptions, type ReportSnapshot, type ReportVersion } from "../../api/reports-api";
import { useAdminDataStore } from "./admin-data";
import { reportAction, reportField, reportMoney, reportPanel, reportTime } from "./report-styles";

const components = {
	A: "Ticket net revenue", B: "Concessions net revenue", C: "Total revenue",
	D: "Movie licensing costs", E: "Concessions cost", F: "Gross profit",
	G1: "Staff wages", G2: "Premises", G3: "Utilities and services", G4: "Other expenses",
	G: "Other costs total", I: "Profit",
};
const inputs = ["B", "D", "E", "G1", "G2", "G3", "G4"] as const;
type Input = { id: string; cinemaId: string; sourceKey: string; revision: number; component: string; amountVnd: number;
	occurredOn: string; reference: string; recordedBy: string; recordedAt: string };
type Profit = { cinemaId: string | null; month: string; totals: Record<string, number>; missing: string[];
	history: Input[]; snapshots: ReportSnapshot[]; allocations: Allocation[]; financialSources: Record<string, { evidenceId: string; occurredAt: string; verifiedAt: string }> };

export default function ProfitReport({ options }: { options: ReportOptions }) {
	const store = useAdminDataStore();
	const [report, setReport] = useState<Profit & ReportVersion>();
	const [editable, setEditable] = useState<Input[]>([]);
	const [edit, setEdit] = useState<Input>();
	const [inputCinema, setInputCinema] = useState(options.cinemas.length === 1 ? options.cinemas[0].id : "");
	const [editorVersion, setEditorVersion] = useState(0);
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState("");
	const [notice, setNotice] = useState("");
	const latestMonth = new Date(options.today.slice(0, 7) + "-01T00:00:00Z");
	latestMonth.setUTCDate(0);
	const maxMonth = latestMonth.toISOString().slice(0, 7);

	function fail(failure: unknown) {
		if (failure instanceof AdminAccessError) store.deny(failure);
		else setError(failure instanceof Error ? failure.message : "The request could not be completed.");
	}
	const cinemaName = (id: string) => options.cinemas.find(item => item.id === id)?.name ?? id;
	async function load(filters: URLSearchParams) {
		const result = await readVersionedReport<Profit>("/profit?" + filters);
		setEditable(result.cinemaId
			? await readReport<Input[]>("/profit/inputs?" + filters)
			: []);
		setReport(result);
	}

	async function search(event: FormEvent<HTMLFormElement>) {
		event.preventDefault();
		if (busy) return;
		const values = new FormData(event.currentTarget);
		const filters = new URLSearchParams({ month: String(values.get("month")) });
		const selected = String(values.get("cinemaId"));
		if (selected) filters.set("cinemaId", selected);
		setBusy(true); setError(""); setNotice(""); setReport(undefined); setEdit(undefined);
		try { await load(filters); }
		catch (failure) { fail(failure); }
		finally { setBusy(false); }
	}

	async function save(event: FormEvent<HTMLFormElement>) {
		event.preventDefault();
		if (!inputCinema || busy) return;
		const values = new FormData(event.currentTarget);
		const input = {
			sourceKey: edit?.sourceKey ?? String(values.get("sourceKey")), expectedRevision: edit?.revision ?? 0,
			component: edit?.component ?? String(values.get("component")), amountVnd: String(values.get("amountVnd")),
			occurredOn: edit?.occurredOn ?? String(values.get("occurredOn")), reference: String(values.get("reference")),
		};
		setBusy(true); setError(""); setNotice("");
		try {
			await mutateAdmin(reportsPath + "/profit/inputs?cinemaId=" + encodeURIComponent(inputCinema), "PUT", input);
			setNotice("Input saved.");
			setEdit(undefined); setEditorVersion(value => value + 1);
			await load(new URLSearchParams({ cinemaId: inputCinema, month: input.occurredOn.slice(0, 7) }));
		} catch (failure) { fail(failure); }
		finally { setBusy(false); }
	}

	function selectInput(item?: Input) {
		if (item) setInputCinema(item.cinemaId);
		setEdit(item); setEditorVersion(value => value + 1);
		if (item) requestAnimationFrame(() => document.getElementById("profit-input-heading")?.focus());
	}

	if (!options.firstOpening) {
		return <p role="status" className={reportPanel}>Configure the first Cinema opening date and its source before entering profit inputs.</p>;
	}
	if (options.firstOpening.slice(0, 7) > maxMonth) {
		return <p role="status" className={reportPanel}>No ended reporting month is available.</p>;
	}
	return <section aria-labelledby="profit-title" className="space-y-4">
		<div className={reportPanel}>
			<h2 id="profit-title" className="mt-0 text-lg">Monthly profit</h2>
			<form onSubmit={search} className="grid items-end gap-3 sm:flex sm:flex-wrap">
				<label className="grid gap-1 text-sm">Cinema<select name="cinemaId" className={reportField}>
					<option value="">All Cinemas</option>{options.cinemas.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select></label>
				<label className="grid gap-1 text-sm">Month<input name="month" type="month" required defaultValue={maxMonth}
					min={options.firstOpening.slice(0, 7)} max={maxMonth} className={reportField} /></label>
				<button className={reportAction} disabled={busy}>Run profit report</button>
			</form>
		</div>
		{busy && <p role="status">Updating profit report…</p>}
		{notice && <p role="status" className="text-sm">{notice}</p>}
		{error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
		<article className={reportPanel}>
			<h3 id="profit-input-heading" tabIndex={-1} className="mt-0">{edit ? "Revise external input" : "Record external input"}</h3>
			<form onSubmit={save} key={editorVersion} className="grid gap-3 sm:grid-cols-2">
				<label className="grid gap-1 text-sm">Input Cinema<select name="inputCinema" required className={reportField}
					value={inputCinema} disabled={busy || !!edit} onChange={event => setInputCinema(event.target.value)}>
					<option value="">Select a Cinema</option>
					{options.cinemas.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
				</select></label>
				<label className="grid gap-1 text-sm">Input<select name="component" className={reportField} disabled={!!edit} defaultValue={edit?.component}>
					{inputs.map(code => <option key={code} value={code}>{code} · {components[code]}</option>)}</select></label>
				<label className="grid gap-1 text-sm">Source key<input name="sourceKey" required maxLength={120} defaultValue={edit?.sourceKey} readOnly={!!edit} className={reportField} /></label>
				<label className="grid gap-1 text-sm">Occurrence date<input name="occurredOn" type="date" required min={options.firstOpening}
					max={latestMonth.toISOString().slice(0, 10)}
					defaultValue={edit?.occurredOn} readOnly={!!edit} className={reportField} /></label>
				<label className="grid gap-1 text-sm">Amount in VND<input name="amountVnd" type="number" step="0.01" required defaultValue={edit?.amountVnd} className={reportField} /></label>
				<label className="grid gap-1 text-sm sm:col-span-2">Source reference<input name="reference" required maxLength={500}
					defaultValue={edit?.reference} className={reportField} /></label>
				<div className="flex flex-wrap gap-2 sm:col-span-2">
					<button className={reportAction} disabled={busy || !inputCinema}>Save input</button>
					{edit && <button className={reportAction + " !bg-[#e8edf1] !text-[#243243]"} type="button" onClick={() => selectInput()}>Cancel edit</button>}
				</div>
			</form>
		</article>
		{report && <>
			<article className={reportPanel}>
				<h3 className="mt-0">{options.cinemas.find(item => item.id === report.cinemaId)?.name ?? "All Cinemas"} · {report.month}</h3>
				<p className="text-sm font-semibold">{report.snapshots.length === (report.cinemaId ? 1 : options.cinemas.length) && report.snapshots.length > 0
					? "Closed month" : report.snapshots.length ? "Combined reporting view" : "Draft view"}</p>
				<ReportExport key={report.id} view={report} />
				{report.snapshots.length > 0 && <SnapshotList snapshots={report.snapshots} cinemaName={cinemaName} />}
				{report.cinemaId && !report.snapshots.length && <CloseMonth kind="BM23" month={report.month} cinemaId={report.cinemaId}
					disabled={busy || report.missing.length > 0} onClose={() => load(new URLSearchParams({ cinemaId: report.cinemaId ?? "", month: report.month }))} />}
				<dl className="grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-4">
					{Object.entries(components).map(([key, label]) => <div key={key} className="rounded-lg bg-[#f5f6fa] p-3">
						<dt className="text-sm">{key} · {label}</dt>
						<dd className="m-0 break-words font-semibold tabular-nums">{key in report.totals ? reportMoney(report.totals[key]) : "Missing input"}</dd>
					</div>)}
				</dl>
				<details><summary className="cursor-pointer font-semibold">Recognition sources ({report.allocations.length})</summary>
					<ul className="space-y-2 pl-5 text-sm">{report.allocations.map(line => {
						const financial = line.financialId ? report.financialSources[line.financialId] : undefined;
						const input = report.history.find(item => item.id === line.inputId);
						return <li key={line.id} className="wrap-anywhere">{line.effectiveOn} · {line.component} · {reportMoney(line.amountVnd)}
							{financial && <> · {financial.evidenceId} · occurred {reportTime(financial.occurredAt)} · verified {reportTime(financial.verifiedAt)}</>}
							{input && <> · {input.reference} · {input.occurredOn}</>}
							{line.adjustmentReason && <> · {line.adjustmentReason} ({line.originalMonth.slice(0, 7)})</>}</li>;
					})}</ul>
				</details>
			</article>
			<article className={reportPanel}>
				<h3 className="mt-0">Input history</h3>
				{report.snapshots.length > 0 && report.cinemaId && <p className="text-sm">Corrections to this source month post to the next open period.</p>}
				{!(report.cinemaId ? editable : report.history).length && <p>No external inputs recorded.</p>}
				<ul className="m-0 list-none space-y-3 p-0">{(report.cinemaId ? editable : report.history).map(item => <li key={item.id} className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-[#f5f6fa] p-3">
					<div className="min-w-0 wrap-anywhere text-sm"><strong>{item.component} · {item.sourceKey} · revision {item.revision}</strong>
						<div>{reportMoney(item.amountVnd)} · {item.occurredOn} · {item.reference}</div>
						<div>Recorded {reportTime(item.recordedAt)} · {item.recordedBy}</div></div>
					{report.cinemaId && editable.find(other => other.sourceKey === item.sourceKey)?.id === item.id &&
						<button type="button" className={reportAction + " !bg-[#e8edf1] !text-[#243243]"} disabled={busy} onClick={() => selectInput(item)}>Revise</button>}
				</li>)}</ul>
			</article>
		</>}
	</section>;
}
