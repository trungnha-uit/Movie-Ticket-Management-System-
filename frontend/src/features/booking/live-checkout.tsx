import { useEffect, useState } from "react";
import { BookingError, endHold, readHold, type HoldResult } from "../../api/seat-holds-api";
import { HoldSummary } from "./live-seat-selection";
import SiteHeader from "../../site-header";

export default function LiveCheckout({ id }: { id: string }) {
 const [result,setResult] = useState<HoldResult>();
 const [error,setError] = useState("");
 const [unauthorized,setUnauthorized] = useState(false);
 const [busy,setBusy] = useState(false);
 const handleError = (e: unknown) => {setError(e instanceof BookingError ? e.message : "Connection lost or timed out. Refresh this Booking to recover its status.");setUnauthorized(e instanceof BookingError && e.status === 401);};
 async function refresh() {
  setBusy(true);
  try {setResult(await readHold(id));setError("");setUnauthorized(false);}catch(e){handleError(e);}finally{setBusy(false);}
 }
 async function end() {
  setBusy(true);
  try {setResult(await endHold(id));setError("");}catch(e){handleError(e);}finally{setBusy(false);}
 }
 useEffect(() => {let alive=true;readHold(id).then(value=>{if(alive)setResult(value);}).catch(e=>{
  if(alive){setError(e instanceof BookingError?e.message:"Booking service unavailable. Refresh to recover this Booking.");setUnauthorized(e instanceof BookingError&&e.status===401);}
 });return()=>{alive=false;};},[id]);
 return <><SiteHeader currentStep={4} scrolled={false}/><main className="mx-auto max-w-3xl p-8"><h1>Booking checkout</h1>
  {error&&<p role="alert">{error}</p>}
  {unauthorized&&<a href={`/login?returnTo=${encodeURIComponent(window.location.pathname+window.location.search)}`}>Sign in to recover Booking</a>}
  {result&&<><HoldSummary result={result}/>
   <a href={`/seat-selection?showtime=${encodeURIComponent(result.hold.showtimeId)}`}>Back to seats</a>
   <p>Only the captured seat total is payable. Online payment is not available yet.</p>
   {result.hold.status==="HELD"&&<button disabled={busy||unauthorized} onClick={end}>End Booking</button>}
  </>}
  <button disabled={busy} onClick={refresh}>Refresh Booking</button>
  <p><a href="/movie-list">Browse movies</a></p>
 </main></>;
}
