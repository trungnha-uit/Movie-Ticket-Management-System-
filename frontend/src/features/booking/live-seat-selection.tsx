import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { ArrowLeft, Armchair, LockKeyhole } from "lucide-react";
import { BookingError, confirmHold, seatMap, type SeatMap, type HoldResult } from "../../api/seat-holds-api";
import CustomerBookingPage from "../../shared/customer-booking-page";
import CinemaSeatMap from "../../shared/cinema-seat-map";
import { getPublicScreening, screeningTime, vietnamDate, type PublicScreening } from "../../api/public-showtimes-api";
import { authPagePath } from "../identity/auth-navigation";

type Pending = { key: string; seatIds: string[] };
const storageKey = (map: SeatMap) => `booking-selection:${map.customerId}:${map.screening.id}`;
function saved(map: SeatMap): Pending | undefined {
 try {
  const value = JSON.parse(sessionStorage.getItem(storageKey(map)) || "null");
  if (value && typeof value.key === "string" && Array.isArray(value.seatIds) && value.seatIds.every((s: unknown) => typeof s === "string")) return value;
 } catch { /* Unavailable or invalid local data cannot establish a hold. */ }
}

export default function LiveSeatSelection({ id }: { id: string }) {
 const navigate = useNavigate();
 const [map, setMap] = useState<SeatMap>();
 const [selected, setSelected] = useState<string[]>([]);
 const [error, setError] = useState("");
 const [unauthorized, setUnauthorized] = useState(false);
 const [busy, setBusy] = useState(false);
 const [pending, setPending] = useState<Pending>();
 const [publicScreening, setPublicScreening] = useState<PublicScreening>();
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
   setPending(undefined); setSelected([]);
   if (result.hold.status === "HELD") {
    navigate(`/ticket-checkout?booking=${encodeURIComponent(result.hold.id)}`);
   } else {
    await refresh();
    setError("The original hold has ended. Select available seats to continue.");
   }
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
 useEffect(() => {
  if (!unauthorized || map) return;
  const controller = new AbortController();
  getPublicScreening(id, controller.signal).then(({ screening }) => {
   if (!controller.signal.aborted) setPublicScreening(screening);
  }).catch(() => { /* The sign-in and browse actions are available without Showtime details. */ });
  return () => controller.abort();
 }, [id, map, unauthorized]);
 const screening = map?.screening ?? publicScreening;
 const showtimeHref = screening ? `/movie-showtime?${new URLSearchParams({
  movie: screening.movieId, on: vietnamDate(new Date(screening.startsAt)), locationId: screening.locationId, cinemaId: screening.cinemaId,
 })}` : undefined;
 const back = <button type="button" onClick={() => navigate(showtimeHref ?? "/movie-list")}>
  <ArrowLeft size={16} aria-hidden="true" /> {showtimeHref ? "Back to showtimes" : "Browse movies"}
 </button>;
 return <CustomerBookingPage step={3} className="seat-selection-page live-seat-page" showtimeHref={showtimeHref}>
  {unauthorized ? <section className="live-seat-guest">
   <span className="live-seat-guest-icon"><Armchair size={27} aria-hidden="true" /></span>
   <h1>Select seats</h1>
   {screening && <div className="live-seat-screening">
    <strong>{screening.movieTitle}</strong>
    <p>{screening.cinemaName} · {screening.hallName}</p>
    <p>{screeningTime(screening.startsAt)} · Vietnam time</p>
   </div>}
   <p>Sign in as a Customer to choose and hold your seats.</p>
   <button className="booking-primary" type="button" onClick={() => navigate(authPagePath("login", `/seat-selection?showtime=${encodeURIComponent(id)}`))}>
    <LockKeyhole size={16} aria-hidden="true" /> Sign in to select seats
   </button>
   {back}
  </section> : <>
   <h1>{screening?.movieTitle ?? "Select seats"}</h1>
   {error && <p role="alert">{error} <button type="button" onClick={refresh}>Try again</button></p>}
   {!map ? (error ? back : <p role="status">Loading seats…</p>) : <>
    <div className="live-seat-layout">
     <section className="live-seat-panel" aria-label="Choose seats">
      <CinemaSeatMap seats={map.seats} selected={selected} limit={map.maxSeats} locked={busy || !!pending}
       onSelect={id => setSelected(old => old.includes(id) ? old.filter(value => value !== id) : [...old, id])} />
     </section>
     <section className="live-seat-panel live-seat-summary" aria-label="Selection summary">
      <h2>Choose seats</h2>
      <p>{map.screening.cinemaName} · {map.screening.hallName}</p>
      <p>{screeningTime(map.screening.startsAt)} · Vietnam time</p>
      <p>{new Intl.NumberFormat("vi-VN", { style: "currency", currency: map.screening.currency }).format(Number(map.screening.basePrice))} / seat</p>
      <p role="status">{selected.length}/{map.maxSeats} seats selected.</p>
      <button className="booking-primary" type="button" disabled={busy || (!pending && (!selected.length || selected.length > map.maxSeats))} onClick={confirm}>
       {busy ? "Holding seats…" : pending ? "Retry and continue to payment" : "Hold seats and continue to payment"}
      </button>
      {back}
      <button type="button" disabled={busy} onClick={refresh}>Refresh availability</button>
     </section>
    </div>
    {map.holds.map(hold => <div key={hold.id}>
     <HoldSummary result={{ hold, serverTime: map.serverTime }} />
     <button className="booking-primary" type="button" onClick={() => navigate(`/ticket-checkout?booking=${encodeURIComponent(hold.id)}`)}>Resume Booking</button>
    </div>)}
   </>}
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
