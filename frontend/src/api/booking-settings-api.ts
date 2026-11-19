import { AdminAccessError } from "./admin-api";

export type BookingSettings = {
	version: number; maxSeats: number; holdMinutes: number; bufferMinutes: number; refundMinutes: number;
	changedAt: string; changedBy: string | null;
};
export type SettingsValues = Pick<BookingSettings, "maxSeats" | "holdMinutes" | "bufferMinutes" | "refundMinutes">;
export class SettingsConflictError extends Error {
	constructor() { super("Another administrator changed these settings. Reload the current settings before saving again."); }
}

async function body(response: Response) {
	if (response.status === 401 || response.status === 403) throw new AdminAccessError(response.status);
	if (response.status === 409) throw new SettingsConflictError();
	if (!response.headers.get("content-type")?.includes("json")) throw new Error("The settings service is unavailable. Please try again.");
	const result = await response.json();
	if (!response.ok) throw new Error(typeof result?.message === "string" ? result.message : "Settings could not be saved. Please try again.");
	return result;
}
function settings(value: BookingSettings): BookingSettings {
	if (!value || !Number.isSafeInteger(value.version) || value.version < 1 || ![value.maxSeats, value.holdMinutes, value.bufferMinutes, value.refundMinutes]
		.every(n => Number.isInteger(n) && n >= 1 && n <= 2147483647) || typeof value.changedAt !== "string"
		|| !(value.changedBy === null || typeof value.changedBy === "string")) throw new Error("The settings service returned an unexpected response.");
	return value;
}
export async function getBookingSettings(signal: AbortSignal): Promise<BookingSettings> {
	return settings(await body(await fetch("/api/v1/admin/settings", { credentials: "include", cache: "no-store", signal })));
}
export async function changeBookingSettings(expectedVersion: number, values: SettingsValues): Promise<BookingSettings> {
	const csrf = await body(await fetch("/api/v1/identity/csrf", { credentials: "include", cache: "no-store", signal: AbortSignal.timeout(180_000) }));
	if (typeof csrf?.token !== "string" || !csrf.token) throw new Error("The account service returned an unexpected response.");
	return settings(await body(await fetch("/api/v1/admin/settings", {
		method: "PUT", credentials: "include", cache: "no-store", signal: AbortSignal.timeout(180_000),
		headers: { "Content-Type": "application/json", "X-CSRF-TOKEN": csrf.token }, body: JSON.stringify({ expectedVersion, ...values }),
	})));
}
