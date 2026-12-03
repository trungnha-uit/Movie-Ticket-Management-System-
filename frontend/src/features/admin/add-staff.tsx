import { useEffect, useRef, useState, type FormEvent } from "react";
import { AdminAccessError, createAdminStaff, type AdminUser } from "../../api/admin-api";
import { adminPrimaryAction } from "./admin-action-styles";

const field = "mt-1 box-border block min-h-11 w-full rounded-lg border border-solid border-[#bbc8d2] bg-white px-3 py-2 text-sm focus-visible:outline-2 focus-visible:outline-[#11766c]";
const secondary = "min-h-11 rounded-lg border border-solid border-[#dce3e9] bg-white px-3 text-sm text-[#344355] hover:bg-[#edf7f3] disabled:opacity-60";

export default function AddStaff({ close, created, denied }: {
	close: () => void;
	created: (staff: AdminUser) => void;
	denied: (error: AdminAccessError) => void;
}) {
	const dialogRef = useRef<HTMLDialogElement>(null);
	const pending = useRef(false);
	const [saving, setSaving] = useState(false);
	const [showPassword, setShowPassword] = useState(false);
	const [error, setError] = useState("");
	useEffect(() => {
		const dialog = dialogRef.current;
		dialog?.showModal();
		return () => dialog?.close();
	}, []);

	async function submit(event: FormEvent<HTMLFormElement>) {
		event.preventDefault();
		if (pending.current) return;
		const form = new FormData(event.currentTarget);
		const fullName = String(form.get("fullName")).trim();
		const email = String(form.get("email")).trim();
		const password = String(form.get("password"));
		if (!fullName || !email) {
			setError("Enter a full name and email address.");
			return;
		}
		if (new TextEncoder().encode(password).length > 72 || !/\d/.test(password)) {
			setError("Use at least 8 characters including a number, up to 72 UTF-8 bytes.");
			return;
		}
		pending.current = true;
		setSaving(true);
		setError("");
		try {
			created(await createAdminStaff({ fullName, email, password }));
		} catch (failure) {
			if (failure instanceof AdminAccessError) denied(failure);
			else setError(failure instanceof Error ? failure.message : "Staff could not be added. Please try again.");
		} finally {
			pending.current = false;
			setSaving(false);
		}
	}

	return <dialog ref={dialogRef} aria-labelledby="add-staff-title"
		onCancel={event => { event.preventDefault(); if (!pending.current) close(); }}
		className="m-auto box-border max-h-[90dvh] w-[min(460px,calc(100%-32px))] overflow-y-auto rounded-2xl border-0 bg-white p-5 text-[#283647] shadow-2xl backdrop:bg-black/50 sm:p-6">
		<h2 id="add-staff-title" className="text-xl font-semibold">Add Staff</h2>
		<form onSubmit={submit} aria-busy={saving} className="mt-4 space-y-4">
			<fieldset disabled={saving} className="m-0 min-w-0 space-y-3 border-0 p-0">
				<label className="block text-sm font-semibold">Full name
					<input className={field} name="fullName" autoComplete="name" maxLength={150} required />
				</label>
				<label className="block text-sm font-semibold">Email
					<input className={field} name="email" type="email" autoComplete="off" maxLength={254} required />
				</label>
				<div>
					<label htmlFor="staff-initial-password" className="text-sm font-semibold">Initial password</label>
					<div className="mt-1 flex items-start gap-2">
						<input id="staff-initial-password" className={field + " !mt-0 min-w-0 flex-1"} name="password" type={showPassword ? "text" : "password"}
							autoComplete="new-password" minLength={8} maxLength={72} aria-describedby="staff-password-help" required />
						<button type="button" className={secondary} onClick={() => setShowPassword(value => !value)}>
							{showPassword ? "Hide password" : "Show password"}
						</button>
					</div>
					<p id="staff-password-help" className="pt-1.5 text-xs text-[#566178]">
						Use 8 or more characters, including a number. Share the password privately.
					</p>
				</div>
			</fieldset>
			{error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
			<div className="flex flex-wrap justify-end gap-2">
				<button type="button" className={secondary} onClick={close} disabled={saving}>Cancel</button>
				<button type="submit" className={adminPrimaryAction} disabled={saving}>{saving ? "Adding Staff…" : "Create Staff"}</button>
			</div>
		</form>
	</dialog>;
}
