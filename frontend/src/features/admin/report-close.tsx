import { useState } from "react";
import { AdminAccessError, mutateAdmin } from "../../api/admin-api";
import { reportsPath, type ReportSnapshot } from "../../api/reports-api";
import { useAdminDataStore } from "./admin-data";
import { reportAction, reportTime } from "./report-styles";

export function SnapshotList({ snapshots, cinemaName }: { snapshots: ReportSnapshot[]; cinemaName: (id: string) => string }) {
	return <details className="mb-3 text-sm">
		<summary className="cursor-pointer font-semibold">Closed periods ({snapshots.length})</summary>
		<ul className="space-y-2 pl-5">{snapshots.map(row => <li key={row.id} className="wrap-anywhere">
			{cinemaName(row.cinemaId)} · {row.month.slice(0, 7)} · Version {row.version} · Cutoff {reportTime(row.cutoff)} Vietnam time · {row.id}
		</li>)}</ul>
	</details>;
}

export function CloseMonth({ kind, cinemaId, month, onClose, disabled }: {
	kind: "BM22" | "BM23"; cinemaId: string; month: string; onClose: () => Promise<void>; disabled?: boolean;
}) {
	const store = useAdminDataStore();
	const [confirm, setConfirm] = useState(false);
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState("");
	async function close() {
		if (busy || disabled) return;
		setBusy(true); setError("");
		try {
			await mutateAdmin(reportsPath + "/close", "POST", { kind, cinemaId, month });
			await onClose();
			setConfirm(false);
		} catch (failure) {
			if (failure instanceof AdminAccessError) store.deny(failure);
			else setError(failure instanceof Error ? failure.message : "Month could not be closed.");
		} finally { setBusy(false); }
	}
	return <div className="mb-3 space-y-2">
		{confirm ? <>
			<p className="m-0 text-sm">Close {month} for this Cinema? The saved snapshot is permanent. Later evidence posts to the next open period.</p>
			<div className="flex flex-wrap gap-2">
				<button type="button" className={reportAction} onClick={close} disabled={busy || disabled}>Confirm close</button>
				<button type="button" className={reportAction + " !bg-[#e8edf1] !text-[#243243]"} onClick={() => setConfirm(false)} disabled={busy}>Cancel</button>
			</div>
		</> : <button type="button" className={reportAction} onClick={() => setConfirm(true)} disabled={disabled}>Close month</button>}
		{busy && <p role="status">Closing month…</p>}
		{error && <p role="alert" className="text-sm text-red-800">{error}</p>}
	</div>;
}
