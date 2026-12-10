import { useEffect, useId, useRef, useState, type FormEvent } from "react";

const field = "mt-1 box-border block min-h-11 w-full rounded-lg border border-solid border-[#bbc8d2] bg-white px-3 py-2 text-sm focus-visible:outline-2 focus-visible:outline-[#11766c]";
const secondary = "min-h-11 rounded-lg border border-solid border-[#dce3e9] bg-white px-3 text-sm text-[#344355] hover:bg-[#edf7f3] disabled:opacity-60";
const primary = "min-h-11 rounded-lg border-0 bg-[#11766c] px-4 py-2 text-sm font-semibold text-white hover:bg-[#106e64] disabled:opacity-60";

export default function WorkspacePasswordDialog({ staff, save, close }: {
	staff?: { fullName: string; email: string };
	save: (newPassword: string, currentPassword: string) => Promise<void>;
	close: () => void;
}) {
	const id = useId();
	const dialogRef = useRef<HTMLDialogElement>(null);
	const doneRef = useRef<HTMLButtonElement>(null);
	const pending = useRef(false);
	const [saving, setSaving] = useState(false);
	const [complete, setComplete] = useState(false);
	const [error, setError] = useState("");
	const title = staff ? "Reset Staff password" : "Change password";

	useEffect(() => {
		const dialog = dialogRef.current;
		dialog?.showModal();
		return () => dialog?.close();
	}, []);

	useEffect(() => {
		if (complete) doneRef.current?.focus();
	}, [complete]);

	async function submit(event: FormEvent<HTMLFormElement>) {
		event.preventDefault();
		if (pending.current) return;
		const form = event.currentTarget;
		const values = new FormData(form);
		const newPassword = String(values.get("newPassword"));
		if (newPassword !== values.get("confirmation")) {
			setError("The new passwords do not match.");
			const confirmation = form.elements.namedItem("confirmation");
			if (confirmation instanceof HTMLInputElement) confirmation.focus();
			return;
		}
		if (!/[0-9]/.test(newPassword) || new TextEncoder().encode(newPassword).length > 72) {
			setError("Use at least 8 characters, including a number, and no more than 72 UTF-8 bytes.");
			return;
		}
		pending.current = true;
		setSaving(true);
		setError("");
		try {
			await save(newPassword, String(values.get("currentPassword") ?? ""));
			form.reset();
			setComplete(true);
		} catch (failure) {
			setError(failure instanceof Error ? failure.message : "The password could not be saved. Please try again.");
		} finally {
			pending.current = false;
			setSaving(false);
		}
	}

	return (
		<dialog
			ref={dialogRef}
			aria-labelledby={id + "-title"}
			onCancel={event => { event.preventDefault(); if (!pending.current) close(); }}
			onKeyDown={event => { if (event.key === "Escape") event.stopPropagation(); }}
			className="m-auto box-border max-h-[90dvh] w-[min(460px,calc(100%-32px))] overflow-y-auto rounded-2xl border-0 bg-white p-5 text-[#283647] shadow-2xl backdrop:bg-black/50 sm:p-6"
		>
			<h2 id={id + "-title"} className="m-0 text-xl font-semibold">{title}</h2>
			{staff && <p className="mt-2 wrap-anywhere text-sm text-[#566178]">{staff.fullName} · {staff.email}</p>}
			{complete ? (
				<div className="mt-4 space-y-4">
					<p role="status" className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-800">
						{staff
							? "Staff password reset. Share the new password privately. Existing Staff sessions will expire."
							: "Your password was changed. Your other sessions will expire."}
					</p>
					<div className="flex justify-end">
						<button type="button" ref={doneRef} className={primary} onClick={close}>Done</button>
					</div>
				</div>
			) : (
				<form onSubmit={submit} aria-busy={saving} className="mt-4 space-y-4">
					<fieldset disabled={saving} className="m-0 min-w-0 space-y-3 border-0 p-0">
						{!staff && <label className="block text-sm font-semibold">Current password
							<input className={field} name="currentPassword" type="password" autoComplete="current-password" maxLength={72} required />
						</label>}
						<label className="block text-sm font-semibold">New password
							<input className={field} name="newPassword" type="password" autoComplete="new-password"
								minLength={8} maxLength={72} aria-describedby={id + "-help"} required />
						</label>
						<p id={id + "-help"} className="text-xs text-[#566178]">
							Use at least 8 characters, including a number, up to 72 UTF-8 bytes.
						</p>
						<label className="block text-sm font-semibold">Confirm new password
							<input className={field} name="confirmation" type="password" autoComplete="new-password" minLength={8} maxLength={72} required />
						</label>
						{staff && <p className="text-sm text-[#566178]">Staff will need the new password to sign in again.</p>}
					</fieldset>
					{error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
					<div className="flex flex-wrap justify-end gap-2">
						<button type="button" className={secondary} onClick={close} disabled={saving}>Cancel</button>
						<button type="submit" className={primary} disabled={saving}>{saving ? "Saving…" : title}</button>
					</div>
				</form>
			)}
		</dialog>
	);
}
