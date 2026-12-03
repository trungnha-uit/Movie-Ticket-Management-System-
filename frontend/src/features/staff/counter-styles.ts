export const panel = "rounded-xl border border-solid border-[#e2e7ee] bg-white p-5 sm:p-6";
export const field = "box-border min-h-11 w-full rounded-lg border border-solid border-[#b8c4d3] bg-white px-3 py-2 text-base text-[#192131] focus-visible:outline-2 focus-visible:outline-[#11766c]";
export const primary = "inline-flex min-h-11 cursor-pointer items-center justify-center rounded-lg border-0 bg-[#11766c] px-4 text-sm font-semibold text-white no-underline hover:bg-[#0b6159] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#11766c] disabled:cursor-not-allowed disabled:opacity-60";
export const secondary = "inline-flex min-h-11 cursor-pointer items-center justify-center rounded-lg border border-solid border-[#b8c4d3] bg-white px-4 text-sm font-semibold text-[#263445] no-underline hover:bg-[#edf3f4] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#11766c] disabled:cursor-not-allowed disabled:opacity-60";

const clock = new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeStyle: "short", timeZone: "Asia/Ho_Chi_Minh" });
export const counterTime = (value: string) => clock.format(new Date(value));
export const counterMoney = (amount: string | number, currency: string) =>
	new Intl.NumberFormat("vi-VN", { style: "currency", currency }).format(Number(amount));
