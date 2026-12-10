import { useEffect, useState } from "react";
import { BookingError, confirmHold, seatMap, type SeatMap, type HoldResult } from "../../api/seat-holds-api";
import CustomerBookingPage from "../../shared/customer-booking-page";
import { screeningTime, vietnamDate } from "../../api/public-showtimes-api";

type Pending = { key: string; seatIds: string[] };
const storageKey = (map: SeatMap) => `booking-selection:${map.customerId}:${map.screening.id}`;
function saved(map: SeatMap): Pending | undefined {
 try {
  const value = JSON.parse(sessionStorage.getItem(storageKey(map)) || "null");
  if (value && typeof value.key === "string" && Array.isArray(value.seatIds) && value.seatIds.every((s: unknown) => typeof s === "string")) return value;
 } catch { /* Unavailable or invalid local data cannot establish a hold. */ }
}

export default function LiveSeatSelection({ id }: { id: string }) {
 const [map, setMap] = useState<SeatMap>();
 const [selected, setSelected] = useState<string[]>([]);
 const [error, setError] = useState("");
 const [unauthorized, setUnauthorized] = useState(false);
 const [busy, setBusy] = useState(false);
 const [confirmed, setConfirmed] = useState<HoldResult>();
 const [pending, setPending] = useState<Pending>();
 function applyMap(value: SeatMap) {
  setMap(value); const operation = saved(value); setPending(operation);
  if (operation) setSelected(operation.seatIds);
  else setSelected(old => old.filter(id => value.seats.some(s => s.id === id && s.state === "AVAILABLE")));
 }
 async function confirm() {
  if (!map) return;
  const operation = pending || { key: crypto.randomUUID(), seatIds: selected };
  // Persist before dispatch. If storage is unavailable, preserve the operation in memory.
  try { sessionStorage.setItem(storageKey(map), JSON.stringify(operation)); } catch { /* in-memory retry */ }
  setPending(operation);
  setBusy(true);
  try {
   const result = await confirmHold(id, operation.seatIds, operation.key);
   try { sessionStorage.removeItem(storageKey(map)); } catch { /* replay remains safe */ }
   setPending(undefined); setConfirmed(result); setSelected([]); await refresh();
  } catch (e) {
   if (e instanceof BookingError && [400,409].includes(e.status)) {
    try { sessionStorage.removeItem(storageKey(map)); } catch { /* no storage */ }
    setPending(undefined); await refresh();
   }
   setError(e instanceof BookingError ? e.message : "Connection lost or timed out. Retry confirmation to recover the same Booking.");
   setUnauthorized(e instanceof BookingError && e.status === 401);
  }
  finally { setBusy(false); }
 }
 async function refresh() {
  try { const value = await seatMap(id); applyMap(value); setError(""); setUnauthorized(false); }
  catch (e) { setError(e instanceof Error ? e.message : "Connection lost. Try again."); setUnauthorized(e instanceof BookingError && e.status === 401); }
 }
 useEffect(() => { let alive = true; seatMap(id).then(value => { if (alive) {
  setMap(value); const operation = saved(value); setPending(operation); if (operation) setSelected(operation.seatIds);
 } }).catch(e => {
  if (alive) { setError(e.message); setUnauthorized(e instanceof BookingError && e.status === 401); }
 }); return () => { alive = false; }; }, [id]);
 const rows = [...new Set(map?.seats.map(s => s.row))].sort();
 return <CustomerBookingPage step={3} className="seat-selection-page">
  <h1>{map?.screening.movieTitle || "Select seats"}</h1>
  {error && <p role="alert">{error} <button onClick={refresh}>Try again</button></p>}
  {unauthorized && <a href={`/login?returnTo=${encodeURIComponent(window.location.pathname + window.location.search)}`}>Sign in to select seats</a>}
  {!map && <p><a href="/movie-list">Browse movies</a></p>}
  {map && <><p>{map.screening.cinemaName} · {map.screening.hallName}</p>
   <p>{screeningTime(map.screening.startsAt)} (Vietnam time) · {map.screening.basePrice} {map.screening.currency} / seat</p>
   <a href={`/movie-showtime?movie=${encodeURIComponent(map.screening.movieId)}&on=${vietnamDate(new Date(map.screening.startsAt))}&locationId=${map.screening.locationId}&cinemaId=${map.screening.cinemaId}`}>Change showtime</a>
   <p className="booking-screen">Screen</p><div className="space-y-2 overflow-auto" aria-label="Seat map">
    {rows.map(row => <div key={row} className="grid gap-2" style={{gridTemplateColumns:`repeat(${map.seats.reduce((max,s)=>Math.max(max,s.column),0)}, 3.5rem)`}}>{map.seats.filter(s => s.row === row).sort((a,b) => a.column-b.column).map(s => {
     const chosen = selected.includes(s.id) || s.state === "SELECTED";
     return <button key={s.id} style={{gridColumn:s.column}} className={`seat-selection-seat rounded border p-3 ${chosen ? "selected bg-black text-white" : s.state === "HELD" ? "bg-amber-200 text-amber-950" : s.state === "BOOKED" ? "bg-slate-300 text-slate-600" : "bg-white text-black"} ${s.state.toLowerCase()}`}
      data-seat-id={s.id} aria-label={`${s.code} ${chosen ? "selected" : s.state}`} aria-pressed={chosen}
      disabled={busy || !!pending || s.state !== "AVAILABLE" || (!chosen && selected.length >= map.maxSeats)}
      onClick={() => setSelected(old => old.includes(s.id) ? old.filter(v => v !== s.id) : [...old,s.id])}>{s.code}</button>;
    })}</div>)}
   </div><p className="booking-legend flex gap-3"><span className="border bg-white px-2">Available</span><span className="bg-amber-200 px-2">Held</span><span className="bg-slate-300 px-2">Booked</span><span className="bg-black px-2 text-white">Selected</span></p><p id="seat-selection-limit">{selected.length}/{map.maxSeats} seats selected. Maximum {map.maxSeats} seats per booking.</p>
   {map.holds.map(h => <section key={h.id}><HoldSummary result={{hold:h,serverTime:map.serverTime}} />
    <a className="booking-action" href={`/ticket-checkout?booking=${encodeURIComponent(h.id)}`}>Resume Booking</a></section>)}
   <button className="booking-primary" disabled={busy || unauthorized || (!pending && (!selected.length || selected.length > map.maxSeats))} onClick={confirm}>{pending ? "Retry confirmation" : "Confirm seats"}</button>
   {confirmed && !map.holds.some(h => h.id === confirmed.hold.id) && <HoldSummary result={confirmed} />}
   <p>Only seat prices are charged. A failed payment keeps the original hold deadline.</p>
   <button onClick={refresh}>Refresh availability</button>
  </>}
 </CustomerBookingPage>;
}

export function HoldSummary({ result }: { result: HoldResult }) {
 return <section aria-label="Booking hold"><h2>Booking {result.hold.id}</h2>
  <p>{result.hold.status} · {result.hold.seatIds.length} seats · {result.hold.total} {result.hold.currency}</p>
  {result.hold.status === "HELD" ? <HoldTimer result={result} /> : <p>Hold ended.</p>}
  <p>Deadline: <time>{result.hold.deadline}</time>. Policy version {result.hold.settingsVersion}.</p>
 </section>;
}

export function HoldTimer({ result }: { result: HoldResult }) {
 const [seconds,setSeconds] = useState(() => Math.max(0,Math.ceil((Date.parse(result.hold.deadline)-Date.parse(result.serverTime))/1000)));
 useEffect(() => {
  const started = performance.now();
  const initial = Date.parse(result.hold.deadline)-Date.parse(result.serverTime);
  const timer = window.setInterval(() => setSeconds(Math.max(0,Math.ceil((initial-(performance.now()-started))/1000))),1000);
  return () => clearInterval(timer);
 },[result]);
 return <p role="timer">{Math.floor(seconds/60)}:{String(seconds%60).padStart(2,"0")} remaining</p>;
}
