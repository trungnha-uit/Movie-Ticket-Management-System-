import { useEffect, useRef, useState, type FormEvent } from "react";
import { AdminAccessError, getStaffAssignment, saveStaffAssignment, type AdminUser, type StaffAssignment } from "../../api/admin-api";
import { getVenues, type VenueSnapshot } from "../../api/venue-api";

const button = "min-h-11 cursor-pointer rounded-lg border-0 px-4 py-2 text-sm font-semibold disabled:cursor-not-allowed disabled:opacity-60";

export default function AdminStaffAssignment({ user, close, saved, denied }: {
	user: AdminUser; close: () => void; saved: () => void; denied: (failure: AdminAccessError) => void;
}) {
	const dialog = useRef<HTMLDialogElement>(null);
	const [assignment, setAssignment] = useState<StaffAssignment>();
	const [venues, setVenues] = useState<VenueSnapshot>();
	const [selection, setSelection] = useState("");
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState("");
	const [reload, setReload] = useState(0);
	useEffect(() => {
		const node = dialog.current;
		node?.showModal();
		return () => node?.close();
	}, []);
	useEffect(() => {
		const controller = new AbortController();
		Promise.all([getStaffAssignment(user.id, controller.signal), getVenues(controller.signal)]).then(([current, options]) => {
			if (controller.signal.aborted) return;
			setAssignment(current);
			setSelection(current.cinemaId ?? "");
			setVenues(options);
		}).catch(failure => {
			if (!controller.signal.aborted) setError(failure.message);
		});
		return () => controller.abort();
	}, [user.id, reload]);

	async function submit(event: FormEvent) {
		event.preventDefault();
		if (!assignment || !selection || busy) return;
		setBusy(true);
		setError("");
		try {
			await saveStaffAssignment(user.id, selection, assignment.version);
			saved();
		} catch (failure) {
			if (failure instanceof AdminAccessError) denied(failure);
			else setError(failure instanceof Error ? failure.message : "Assignment could not be saved.");
		} finally { setBusy(false); }
	}

	return <dialog ref={dialog} aria-labelledby="assign-cinema-title" onCancel={event => { event.preventDefault(); if (!busy) close(); }}
		className="w-[min(460px,calc(100%-40px))] rounded-2xl border-0 p-6 text-[#283647] shadow-2xl backdrop:bg-black/50">
		<form onSubmit={submit}>
			<h2 id="assign-cinema-title" className="mt-0 text-xl">Assign Cinema</h2>
			<p className="text-sm">{user.fullName}</p>
			{!assignment && !error && <p role="status">Loading assignment...</p>}
			{assignment && venues && <label className="block text-sm font-semibold">
				Cinema
				<select required value={selection} disabled={busy} onChange={event => setSelection(event.target.value)}
					className="mt-2 block min-h-11 w-full rounded-lg border border-solid border-[#b8c4d3] bg-white px-3 text-base">
					<option value="" disabled>Select a Cinema</option>
					{venues.locations.map(location => <optgroup label={location.name} key={location.id}>
						{venues.cinemas.filter(cinema => cinema.locationId === location.id).map(cinema =>
							<option value={cinema.id} key={cinema.id}>{cinema.name}</option>)}
					</optgroup>)}
				</select>
			</label>}
			{error && <div role="alert" className="mt-3 text-sm text-red-800"><p>{error}</p>
				<button type="button" className={button} onClick={() => { setError(""); setAssignment(undefined); setReload(n => n + 1); }}>Reload assignment</button>
			</div>}
			<div className="mt-5 flex flex-wrap justify-end gap-2">
				<button type="button" className={button} disabled={busy} onClick={close}>Cancel</button>
				<button type="submit" className={button + " bg-[#11766c] text-white"} aria-busy={busy}
					disabled={!assignment || !selection || selection === assignment.cinemaId || busy}>Save assignment</button>
			</div>
		</form>
	</dialog>;
}
