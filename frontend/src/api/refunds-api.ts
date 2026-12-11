import { bookingMutation, bookingRequest } from "./seat-holds-api";

export const refundStatus = {
	PENDING_REVIEW: "Pending review", APPROVED: "Approved · awaiting transfer confirmation", PROCESSING: "Processing",
	UNCERTAIN: "Awaiting verification", COMPLETED: "Refund completed", REJECTED: "Rejected", CLOSED_FAILED: "Closed without refund",
} as const;
export type RefundStatus = keyof typeof refundStatus;
export type Refund = { id: string; bookingId: string; requestedAt: string; amount: number; currency: string;
	seatIds: string[]; reason: string; status: RefundStatus; decisionReason: string | null; version: number };
export type RefundOptions = { cutoff: string; serverTime: string; eligible: boolean; seats: { id: string; label: string; amount: number }[];
	concessionRefund?: number; unrefundedSeats?: number };
export type RefundPage = { items: Refund[]; hasMore: boolean };

export const refundMoney = (amount: number, currency = "VND") =>
	new Intl.NumberFormat("vi-VN",{ style:"currency", currency }).format(amount);
export const refundDate = (time: string) => new Intl.DateTimeFormat("en-GB",{
	dateStyle:"medium",timeStyle:"short",timeZone:"Asia/Ho_Chi_Minh",
}).format(new Date(time));
export const optionsForRefund = (booking: string, signal: AbortSignal) =>
	bookingRequest<RefundOptions>("bookings/" + encodeURIComponent(booking) + "/refund-options", { signal });
export const submitRefund = (booking: string, key: string, seatIds: string[], reason: string) =>
	bookingMutation<Refund>("bookings/" + encodeURIComponent(booking) + "/refund-requests", { seatIds, reason }, key);
export const myRefunds = (page: number, signal: AbortSignal) =>
	bookingRequest<RefundPage>("refund-requests?page=" + page, { signal });
export function adminRefunds(page: number, status: RefundStatus | "", signal: AbortSignal) {
	const query = new URLSearchParams({ page: String(page) });
	if (status) query.set("status",status);
	return bookingRequest<RefundPage>("admin/refund-requests?" + query, { signal });
}
export const decideRefund = (refund: Refund, key: string, decision: "APPROVE" | "REJECT", reason: string) =>
	bookingMutation<Refund>("admin/refund-requests/" + encodeURIComponent(refund.id) + "/decision",
		{ decision, reason, expectedVersion: refund.version }, key);
export const manualRefundQuote = (id: string) =>
	bookingRequest<{ amount: number; currency: string }>("admin/refund-requests/" + encodeURIComponent(id) + "/manual-quote");
export const confirmManualRefund = (refund: Refund, key: string, reference: string, occurredAt: string) =>
	bookingMutation<Refund>("admin/refund-requests/" + encodeURIComponent(refund.id) + "/confirm-manual",
		{ reference, occurredAt, expectedVersion: refund.version }, key);
