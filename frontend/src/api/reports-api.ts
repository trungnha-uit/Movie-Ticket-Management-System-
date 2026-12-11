import { adminResponse } from "./admin-api";

export const reportsPath = "/api/v1/admin/reports";
export type ReportOptions = {
	firstOpening: string | null; openingSource: string; today: string;
	cinemas: { id: string; name: string }[]; methods: string[]; testPayments?: boolean;
};
export type Allocation = {
	id: string; cinemaId: string; financialId: string | null; inputId: string | null; component: string;
	originalMonth: string; recognitionMonth: string; effectiveOn: string;
	amountVnd: number; adjustmentReason: string | null; recordedAt: string;
};
export type ReportSnapshot = { id: string; cinemaId: string; month: string; version: number; cutoff: string; closedBy: string; closedAt: string };
export type Revenue = {
	filters: { from: string; through: string; cinemaId: string | null; method: string; includeTestPayments?: boolean };
	snapshots: ReportSnapshot[]; gross: number; refunds: number; net: number; paidOrders: number; average: number;
	lines: { allocation: Allocation; environment?: string; source: { id: string; method: string; occurredAt: string; verifiedAt: string; evidenceId: string } }[];
};
export async function readReport<T>(path: string, signal?: AbortSignal): Promise<T> {
	return adminResponse(await fetch(reportsPath + path, { cache: "no-store", signal }));
}


export type ReportVersion = { id: string; version: number; cutoff: string };
export async function readVersionedReport<T>(path: string): Promise<T & ReportVersion> {
	const { report, ...version } = await readReport<ReportVersion & { report: T }>(path);
	return { ...report, ...version };
}
