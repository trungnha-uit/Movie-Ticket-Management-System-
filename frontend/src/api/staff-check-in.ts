export type StaffShowtime = { id: string; movie: string; hall: string; startsAt: string; opensAt: string; closesAt: string };
export type StaffDashboard = { cinema: string | null; serverTime: string; showtimes: StaffShowtime[] };
export type Scan = { showtimeId: string; qrToken: string };
export type PickupItem = { name: string; quantity: number };
export type Preview = { result: string; rights: {
	purchasedCount: number; admittedCount: number; refundedCount: number; blockedCount: number; remainingAdmissions: number;
} | null };
export type CheckIn = { result: string; admittedCount: number; remainingAdmissions: number | null; processedAt: string; pickupItems?: PickupItem[] };

async function read<T>(response: Response): Promise<T> {
	if (response.status === 401) throw new Error("Your session expired. Sign in again.");
	if (response.status === 403) throw new Error("This action requires Staff access to the assigned cinema.");
	if (response.status === 409) throw new Error("This request ID was already used with different check-in details.");
	if (!response.ok) throw new Error("Check-in service could not complete the request. Try again.");
	return response.json() as Promise<T>;
}

export async function getStaffDashboard(signal: AbortSignal) {
	return read<StaffDashboard>(await fetch("/api/v1/staff/showtimes", { cache: "no-store", signal }));
}

async function send<T>(path: string, payload: Scan, key?: string) {
	const signal = AbortSignal.timeout(30_000);
	const { token } = await read<{ token: string }>(await fetch("/api/v1/identity/csrf", { cache: "no-store", signal }));
	return read<T>(await fetch(path, {
		method: "POST", cache: "no-store", signal,
		headers: { "Content-Type": "application/json", "X-CSRF-TOKEN": token, ...(key ? { "Idempotency-Key": key } : {}) },
		body: JSON.stringify(payload),
	}));
}

export function previewTicket(payload: Scan) {
	return send<Preview>("/api/v1/staff/check-ins/preview", payload);
}

export function confirmCheckIn(payload: Scan & { count: number }, key: string) {
	return send<CheckIn>("/api/v1/staff/check-ins", payload, key);
}
