export const reportPanel = "min-w-0 rounded-xl border border-solid border-[#dfe5eb] bg-white p-4 sm:p-5";
export const reportAction = "min-h-11 cursor-pointer rounded-lg border-0 bg-[#11766c] px-4 text-sm font-semibold text-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#11766c] disabled:cursor-not-allowed disabled:opacity-60";
export const reportField = "box-border block min-h-11 w-full rounded-lg border border-solid border-[#bbc8d2] bg-white px-3 text-sm text-[#243243] focus-visible:outline-2 focus-visible:outline-[#11766c]";
export const reportMoney = (value: number) => new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND", maximumFractionDigits: 2 }).format(value);
export const reportTime = (value: string) => new Intl.DateTimeFormat("en-GB", { timeZone: "Asia/Ho_Chi_Minh", dateStyle: "medium", timeStyle: "short" }).format(new Date(value));

