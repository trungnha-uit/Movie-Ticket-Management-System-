import { bookingMutation, bookingRequest } from "./seat-holds-api";

export type PaymentAttempt = {
 id: string; bookingId: string; method: string; provider: string; environment: string;
 status: "CREATED" | "PENDING" | "UNKNOWN" | "SUCCESS" | "FAILED" | "CANCELLED";
 active: boolean; amount: number; currency: string; providerAmount: number; providerCurrency: string;
 checkout: { orderReference: string; redirectUrl: string | null; qrUrl: string | null; qrPayload?: string | null } | null;
};
export const paymentMethods = () => bookingRequest<{ methods: string[] }>("payment-methods");
export const latestPayment = (id: string) => bookingRequest<{ attempt: PaymentAttempt | null }>(`bookings/${encodeURIComponent(id)}/payment-attempts/latest`);
export const startPayment = (id: string, method: string, key: string, concessionsRevision = 0) =>
 bookingMutation<PaymentAttempt>(`bookings/${encodeURIComponent(id)}/payment-attempts`, { method, concessionsRevision }, key);
export const refreshPayment = (id: string) => bookingMutation<{ attempt: PaymentAttempt | null }>(`bookings/${encodeURIComponent(id)}/payment-attempts/refresh`, {});
