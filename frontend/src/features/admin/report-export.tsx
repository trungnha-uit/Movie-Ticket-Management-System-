import { useState } from "react";
import { AdminAccessError, adminResponse } from "../../api/admin-api";
import { reportsPath, type ReportVersion } from "../../api/reports-api";
import { useAdminDataStore } from "./admin-data";
import { reportAction, reportTime } from "./report-styles";

export default function ReportExport({ view }: { view: ReportVersion }) {
	const store = useAdminDataStore();
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState("");
	async function download() {
		if (busy) return;
		setBusy(true); setError("");
		try {
			const response = await fetch(reportsPath + "/views/" + encodeURIComponent(view.id) + "/xlsx", { cache: "no-store" });
			if (!response.ok) await adminResponse(response);
			const file = await response.blob();
			const url = URL.createObjectURL(file);
			const link = document.createElement("a");
			link.href = url;
			link.download = "cinema-report-" + view.id + ".xlsx";
			link.click();
			setTimeout(() => URL.revokeObjectURL(url), 1000);
		} catch (failure) {
			if (failure instanceof AdminAccessError) store.deny(failure);
			else setError(failure instanceof Error ? failure.message : "Excel download failed.");
		} finally { setBusy(false); }
	}
	return <div className="my-3">
		<div className="flex flex-wrap items-center justify-between gap-3">
			<p className="m-0 text-xs text-[#4c576a]">View version {view.version} · Cutoff {reportTime(view.cutoff)} Vietnam time</p>
			<button type="button" disabled={busy} className={reportAction} onClick={download}>{busy ? "Preparing Excel…" : "Export Excel"}</button>
		</div>
		{error && <p role="alert" className="text-sm text-red-800">{error}</p>}
	</div>;
}
