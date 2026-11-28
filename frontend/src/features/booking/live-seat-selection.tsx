import { useEffect, useRef, useState } from "react";
import { BookingError, confirmHold, seatMap, type SeatMap, type HoldResult } from "../../api/seat-holds-api";
import SiteHeader from "../../site-header";

export default function LiveSeatSelection({ id }: { id: string }) {
 const [map, setMap] = useState<SeatMap>();
 const [selected, setSelected] = useState<string[]>([]);
 const [error, setError] = useState("");
 const [unauthorized, setUnauthorized] = useState(false);
 const [busy, setBusy] = useState(false);
 const [confirmed, setConfirmed] = useState<HoldResult>();
 const key = useRef(crypto.randomUUID());
 async function confirm() {
  setBusy(true);
  try { const result = await confirmHold(id, selected, key.current); setConfirmed(result); setSelected([]); await refresh(); }
  catch (e) { setError(e instanceof Error ? e.message : "Connection lost. Retry the same selection."); }
  finally { setBusy(false); }
 }
 async function refresh() {
  try { const value = await seatMap(id); setMap(value); setError(""); setUnauthorized(false); }
  catch (e) { setError(e instanceof Error ? e.message : "Connection lost. Try again."); setUnauthorized(e instanceof BookingError && e.status === 401); }
 }
 useEffect(() => { let alive = true; seatMap(id).then(value => { if (alive) setMap(value); }).catch(e => {
  if (alive) { setError(e.message); setUnauthorized(e instanceof BookingError && e.status === 401); }
 }); return () => { alive = false; }; }, [id]);
 const rows = [...new Set(map?.seats.map(s => s.row))].sort();
 return <><SiteHeader currentStep={2} scrolled={false} /><main className="mx-auto max-w-4xl p-8">
  <h1>{map?.screening.movieTitle || "Select seats"}</h1>
  {error && <p role="alert">{error} <button onClick={refresh}>Try again</button></p>}
  {unauthorized && <a href={`/login?returnTo=${encodeURIComponent(window.location.pathname + window.location.search)}`}>Sign in to select seats</a>}
  {map && <><p>{map.screening.cinemaName} · {map.screening.hallName}</p>
   <p>Screen</p><div className="space-y-2 overflow-auto" aria-label="Seat map">
    {rows.map(row => <div key={row} className="flex gap-2">{map.seats.filter(s => s.row === row).sort((a,b) => a.column-b.column).map(s => {
     const chosen = selected.includes(s.id) || s.state === "SELECTED";
     return <button key={s.id} className={`seat-selection-seat rounded border p-3 ${chosen ? "selected bg-black text-white" : ""} ${s.state.toLowerCase()}`}
      data-seat-id={s.id} aria-label={`${s.code} ${chosen ? "selected" : s.state}`} aria-pressed={chosen}
      disabled={busy || s.state !== "AVAILABLE" || (!chosen && selected.length >= map.maxSeats)}
      onClick={() => setSelected(old => old.includes(s.id) ? old.filter(v => v !== s.id) : [...old,s.id])}>{s.code}</button>;
    })}</div>)}
   </div><p>Available · Held · Booked · Selected</p><p id="seat-selection-limit">{selected.length}/{map.maxSeats} seats selected. Maximum {map.maxSeats} seats per booking.</p>
   {map.holds.map(h => <p key={h.id}>Your hold: {h.id} · {h.deadline}</p>)}
   <button disabled={busy || !selected.length || selected.length > map.maxSeats || !!confirmed} onClick={confirm}>Confirm seats</button>
   {confirmed && <HoldSummary result={confirmed} />}
   <button onClick={refresh}>Refresh availability</button>
  </>}
 </main></>;
}

export function HoldSummary({ result }: { result: HoldResult }) {
 const [seconds,setSeconds] = useState(() => Math.max(0,Math.ceil((Date.parse(result.hold.deadline)-Date.parse(result.serverTime))/1000)));
 useEffect(() => {
  const started = performance.now();
  const initial = Date.parse(result.hold.deadline)-Date.parse(result.serverTime);
  const timer = window.setInterval(() => setSeconds(Math.max(0,Math.ceil((initial-(performance.now()-started))/1000))),1000);
  return () => clearInterval(timer);
 },[result]);
 return <section aria-label="Booking hold"><h2>Booking {result.hold.id}</h2>
  <p>{result.hold.status} · {result.hold.seatIds.length} seats · {result.hold.total} {result.hold.currency}</p>
  <p role="timer">{Math.floor(seconds/60)}:{String(seconds%60).padStart(2,"0")} remaining</p>
  <p>Deadline: <time>{result.hold.deadline}</time>. Policy version {result.hold.settingsVersion}.</p>
 </section>;
}
