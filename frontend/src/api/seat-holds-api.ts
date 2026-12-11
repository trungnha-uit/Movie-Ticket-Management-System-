import type { PublicScreening } from "./public-showtimes-api";

export type ConcessionItem = { id: string; name: string; price: number };
export type ConcessionLine = ConcessionItem & { quantity: number };
export type Hold = { id: string; showtimeId: string; status: string; deadline: string; total: string; currency: string;
 concessions?: ConcessionLine[]; concessionsRevision?: number;
 settingsVersion: number; maxSeats: number; holdMinutes: number; refundMinutes: number; seatIds: string[] };
export type SeatMap = { customerId: string; screening: PublicScreening; seats: { id: string; code: string; row: string; column: number; state: string }[];
 holds: Hold[]; maxSeats: number; serverTime: string };
export class BookingError extends Error {
 status: number;
 constructor(status: number, message: string) { super(message); this.status = status; }
}
export async function bookingRequest<T>(path: string, init?: RequestInit): Promise<T> {
 const response = await fetch(`/api/v1/${path}`, { credentials: "include", cache: "no-store", signal: AbortSignal.timeout(180000), ...init });
 if (response.status === 401) throw new BookingError(401,"Your session expired. Sign in to recover this Booking.");
 if (!response.headers.get("content-type")?.includes("json")) throw new Error("Booking service unavailable. Retry to recover the same request.");
 const result = await response.json();
 if (!response.ok) throw new BookingError(response.status, result.message || "Booking could not be loaded.");
 return result;
}
export const seatMap = (id: string) => bookingRequest<SeatMap>(`showtimes/${encodeURIComponent(id)}/seats`);
export type HoldResult = { hold: Hold; serverTime: string };
export type CheckoutSummary = {
 movieId: string; movieTitle: string; cinema: string; hall: string; startsAt: string; seatLabels: string[]; concessionMenu?: ConcessionItem[];
};
export type CheckoutResult = HoldResult & { summary?: CheckoutSummary };
export const readHold = (id: string) => bookingRequest<CheckoutResult>(`bookings/${encodeURIComponent(id)}`);
export async function bookingMutation<T>(path: string, payload: object, key?: string): Promise<T> {
 const csrf = await bookingRequest<{token: string}>("identity/csrf");
 return bookingRequest<T>(path, { method: "POST", headers: { "Content-Type": "application/json", "X-CSRF-TOKEN": csrf.token,
  ...(key ? { "Idempotency-Key": key } : {}) }, body: JSON.stringify(payload) });
}
export const confirmHold = (showtimeId: string, seatIds: string[], key: string) => bookingMutation<HoldResult>("bookings/holds", {showtimeId, seatIds}, key);
export const endHold = (id: string) => bookingMutation<HoldResult>(`bookings/${encodeURIComponent(id)}/end`, {});
export const updateConcessions = (id: string, revision: number, items: Pick<ConcessionLine, "id" | "quantity">[]) =>
 bookingMutation<CheckoutResult>(`bookings/${encodeURIComponent(id)}/concessions`, { revision, items });
export const openBookingDetail = (id: string) => bookingMutation<CheckoutResult>(`bookings/${encodeURIComponent(id)}/detail`, {});
