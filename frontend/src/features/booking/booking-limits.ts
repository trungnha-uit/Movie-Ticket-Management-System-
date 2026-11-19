import { useEffect, useState } from "react";

export type SelectionPolicy = { version: number; maxSeats: number };

// A preview never establishes a captured Booking policy or extends a hold.
export function useBookingPolicy(enabled: boolean) {
	const [policy, setPolicy] = useState<SelectionPolicy | null>(null);
	const [error, setError] = useState("");
	const [attempt, setAttempt] = useState(0);
	useEffect(() => {
		if (!enabled) return;
		const controller = new AbortController();
		let latest = 0;
		async function read() {
			const request = ++latest;
			try {
				const response = await fetch("/api/v1/booking/settings", { credentials: "include", cache: "no-store", signal: AbortSignal.any([controller.signal, AbortSignal.timeout(180_000)]) });
				if (!response.ok || !response.headers.get("content-type")?.includes("json")) throw new Error();
				const body = await response.json();
				if (!Number.isSafeInteger(body?.version) || body.version < 1 || !Number.isInteger(body?.maxSeats) || body.maxSeats < 1 || body.maxSeats > 2147483647) throw new Error();
				if (!controller.signal.aborted && request === latest) { setPolicy(body); setError(""); }
			} catch {
				if (!controller.signal.aborted && request === latest) { setPolicy(null); setError("Booking limits could not be loaded. Try again before continuing."); }
			}
		}
		void read();
		window.addEventListener("focus", read);
		return () => { controller.abort(); window.removeEventListener("focus", read); };
	}, [enabled, attempt]);
	return { policy, error, refresh: () => setAttempt(value => value + 1) };
}
