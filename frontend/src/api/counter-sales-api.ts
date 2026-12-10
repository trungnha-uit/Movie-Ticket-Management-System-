import type { PaymentAttempt } from "./payments-api";
import { bookingMutation, bookingRequest, type Hold, type SeatMap } from "./seat-holds-api";
import type { CheckIn } from "./staff-check-in";

export type Buyer = { name: string; contact: string; method: "CASH" | "BANK_TRANSFER" };
export type CounterSale = { hold: Hold; buyer: Buyer; serverTime: string };
export type CounterSelection = { showtimeId: string; seatIds: string[]; buyer: Omit<Buyer, "method">; method: Buyer["method"] };
export type CounterSeatMap = { showtimeId: string; seats: SeatMap["seats"]; maxSeats: number; price: string; currency: string; bankTransferAvailable: boolean };
export type CounterTicket = { id: string; bookingId: string; buyerName: string; admittedCount: number; qrToken: string | null;
	details: { movie: string; cinema: string; hall: string; showtime: { starts_at: string }; seats: string[];
		price: number; currency: string; buyer_contact?: string } };

const sales = "staff/bookings";
const sale = (id: string) => sales + "/" + encodeURIComponent(id);
export type StaffPurchaseStatus = { bookingId: string; bookingStatus: string; collectionRecorded: boolean; ticketIssued: boolean };
export const staffPurchaseStatus = (id: string) => bookingRequest<StaffPurchaseStatus>(sale(id) + "/purchase-status");
export const counterSeats = (id: string, signal: AbortSignal) =>
	bookingRequest<CounterSeatMap>("staff/showtimes/" + encodeURIComponent(id) + "/counter-seats", { signal });
export const counterSales = (page: number, signal: AbortSignal) => bookingRequest<{ items: CounterSale[]; hasMore: boolean }>(
	sales + "?page=" + page, { signal });
export const counterHold = (input: CounterSelection, key: string) => bookingMutation<CounterSale>(sales, input, key);
export const counterSale = (id: string) => bookingRequest<CounterSale>(sale(id));
export const releaseCounterHold = (id: string) => bookingMutation(sale(id) + "/end", {});
export const collectCash = (id: string, key: string) => bookingMutation(sale(id) + "/cash-receipt", {}, key);
export const counterTicket = (id: string) => bookingRequest<CounterTicket>(sale(id) + "/ticket");
export const exportCounterTicket = (id: string) => bookingMutation<CounterTicket>(sale(id) + "/ticket", {});
export const counterAdmission = (id: string, key: string) => bookingMutation<CheckIn>(sale(id) + "/admission", {}, key);
export const latestTransfer = (id: string) => bookingRequest<{ attempt: PaymentAttempt | null }>(sale(id) + "/payment-attempts/latest");
export const startTransfer = (id: string, key: string) => bookingMutation<PaymentAttempt>(sale(id) + "/payment-attempts", {}, key);
export const refreshTransfer = (id: string) => bookingMutation<{ attempt: PaymentAttempt | null }>(sale(id) + "/payment-attempts/refresh", {});
