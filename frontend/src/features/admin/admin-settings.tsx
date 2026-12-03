import { useEffect, useState } from "react";
import { AdminAccessError } from "../../api/admin-api";
import { changeBookingSettings, getBookingSettings, SettingsConflictError, type BookingSettings, type SettingsValues } from "../../api/booking-settings-api";
import { useAdminDataStore } from "./admin-data";
import { adminPrimaryAction } from "./admin-action-styles";

const fields = [
	["maxSeats", "Maximum seats per booking", "seats"],
	["holdMinutes", "Seat hold duration", "minutes"],
	["bufferMinutes", "Showtime buffer", "minutes"],
	["refundMinutes", "Refund advance notice", "minutes"],
] as const;
const button = "rounded-lg border border-solid border-[#dce3e9] bg-white px-4 py-3 text-sm text-[#344355] disabled:opacity-40";

function SettingsForm({ current, saved, reload }: { current: BookingSettings; saved: (next: BookingSettings) => void; reload: () => void }) {
	const store = useAdminDataStore();
	const [draft, setDraft] = useState(() => Object.fromEntries(fields.map(([key]) => [key, String(current[key])])));
	const [saving, setSaving] = useState(false);
	const [error, setError] = useState("");
	const [conflict, setConflict] = useState(false);
	async function submit(event: React.SubmitEvent<HTMLFormElement>) {
		event.preventDefault();
		if (saving || conflict) return;
		const values: SettingsValues = { maxSeats: 0, holdMinutes: 0, bufferMinutes: 0, refundMinutes: 0 };
		for (const [key, label] of fields) {
			const raw = draft[key];
			if (!/^[0-9]+$/.test(raw) || !Number.isInteger(Number(raw)) || Number(raw) < 1 || Number(raw) > 2147483647) {
				setError(`${label}: enter a positive whole number (1–2147483647).`); return;
			}
			values[key] = Number(raw);
		}
		setSaving(true); setError("");
		try { saved(await changeBookingSettings(current.version, values)); }
		catch (err) {
			if (err instanceof AdminAccessError) store.deny(err);
			else { setConflict(err instanceof SettingsConflictError); setError(err instanceof Error ? err.message : "Settings could not be saved."); }
		} finally { setSaving(false); }
	}
	return <form noValidate onSubmit={submit} className="max-w-2xl space-y-6 rounded-xl border border-solid border-[#e4e9ef] bg-white p-6">
		<fieldset disabled={saving} className="m-0 grid gap-5 border-0 p-0 sm:grid-cols-2">
			{fields.map(([key, label, unit]) => <label key={key} htmlFor={`settings-${key}`} className="text-sm font-semibold">
				{label} <span className="font-normal text-[#697387]">({unit})</span>
				<input id={`settings-${key}`} name={key} type="text" inputMode="numeric" required value={draft[key]}
					onChange={event => setDraft({ ...draft, [key]: event.target.value })}
					aria-describedby="settings-guidance" className="mt-2 box-border block w-full rounded-lg border border-solid border-[#dce3e9] bg-white p-3 text-sm" />
			</label>)}
		</fieldset>
		<p id="settings-guidance" className="text-sm leading-6 text-[#697387]">Changes apply to new bookings and showtimes. Existing purchases keep their agreed limits and deadlines. Cinema check-in windows are configured separately.</p>
		<p className="text-xs text-[#697387]">Version {current.version} · Effective {new Date(current.changedAt).toLocaleString("en-GB", { timeZone: "Asia/Ho_Chi_Minh" })} (Vietnam time)<br />
			{current.changedBy ? `Saved by ${current.changedBy}` : "Initial system policy"}</p>
		{error && <p role="alert" className="text-sm text-[#b23f31]">{error}</p>}
		<div className="flex flex-wrap gap-3">
			<button type="submit" disabled={saving || conflict} className={adminPrimaryAction}>{saving ? "Saving…" : "Save settings"}</button>
			<button type="button" disabled={saving} className={button} onClick={reload}>Reload current settings</button>
		</div>
	</form>;
}

export default function AdminSettings() {
	const store = useAdminDataStore();
	const [current, setCurrent] = useState<BookingSettings | null>(null);
	const [error, setError] = useState("");
	const [attempt, setAttempt] = useState(0);
	const [notice, setNotice] = useState("");
	useEffect(() => {
		const controller = new AbortController();
		getBookingSettings(AbortSignal.any([controller.signal, AbortSignal.timeout(180_000)])).then(value => {
			if (!controller.signal.aborted) setCurrent(value);
		}).catch(err => {
			if (controller.signal.aborted) return;
			if (err instanceof AdminAccessError) store.deny(err);
			else setError(err instanceof Error ? err.message : "Settings could not be loaded.");
		});
		return () => controller.abort();
	}, [attempt, store]);
	function reload() { setCurrent(null); setError(""); setNotice(""); setAttempt(value => value + 1); }
	return <section aria-label="Booking and scheduling settings">
		<h1 className="text-2xl font-semibold">Booking and scheduling settings</h1>
		<p className="pb-6 pt-2 text-sm text-[#697387]">System-wide settings for every cinema.</p>
		{notice && <p role="status" className="pb-4 text-sm text-[#137f73]">{notice}</p>}
		{current ? <SettingsForm key={current.version} current={current} reload={reload} saved={next => {
			setCurrent(next); setNotice(`Settings saved as version ${next.version}.`);
		}} /> : <div role={error ? "alert" : "status"}>
			<p>{error || "Loading settings…"}</p>{error && <button type="button" className={button} onClick={reload}>Try again</button>}
		</div>}
	</section>;
}
