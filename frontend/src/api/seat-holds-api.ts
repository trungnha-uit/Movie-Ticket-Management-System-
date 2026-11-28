import type { PublicScreening } from "./public-showtimes-api";

export type Hold = { id: string; showtimeId: string; status: string; deadline: string; total: string; currency: string;
 settingsVersion: number; maxSeats: number; holdMinutes: number; refundMinutes: number; seatIds: string[] };
export type SeatMap = { screening: PublicScreening; seats: { id: string; code: string; row: string; column: number; state: string }[];
 holds: Hold[]; maxSeats: number; serverTime: string };
export class BookingError extends Error {
 status: number;
 constructor(status: number, message: string) { super(message); this.status = status; }
}
export async function bookingRequest<T>(path: string, init?: RequestInit): Promise<T> {
 const response = await fetch(`/api/v1/${path}`, { credentials: "include", cache: "no-store", signal: AbortSignal.timeout(180000), ...init });
 const result = await response.json();
 if (!response.ok) throw new BookingError(response.status, result.message || "Booking could not be loaded.");
 return result;
}
export const seatMap = (id: string) => bookingRequest<SeatMap>(`showtimes/${encodeURIComponent(id)}/seats`);
