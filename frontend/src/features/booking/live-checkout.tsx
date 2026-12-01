import { useCallback, useEffect, useRef, useState } from "react";
import { BookingError, endHold, readHold, type HoldResult } from "../../api/seat-holds-api";
import { HoldSummary } from "./live-seat-selection";
import CustomerBookingPage from "../../shared/customer-booking-page";
import { QRCodeSVG } from "qrcode.react";
import { latestPayment, paymentMethods, refreshPayment, startPayment, type PaymentAttempt } from "../../api/payments-api";

const labels: Record<string,string> = { BANK_TRANSFER: "Bank transfer · SePay Test", CARD: "Card · PayPal Sandbox", FAKE: "Fake payment · Test only" };
type PaymentRequest = { key: string; method: string };
function savedRequest(name: string): PaymentRequest | null {
 try {
  const raw=sessionStorage.getItem(name);if(!raw)return null;
  const value=JSON.parse(raw);
  return typeof value.key==="string"&&typeof value.method==="string"?value:null;
 }catch{return null;}
}

export default function LiveCheckout({ id }: { id: string }) {
 const [result,setResult] = useState<HoldResult>();
 const [error,setError] = useState("");
 const [unauthorized,setUnauthorized] = useState(false);
 const [busy,setBusy] = useState(false);
 const [attempt,setAttempt] = useState<PaymentAttempt | null>(null);
 const [methods,setMethods] = useState<string[]>([]);
 const [method,setMethod] = useState("");
 const [paymentReady,setPaymentReady] = useState(false);
 const request = useRef<PaymentRequest | null>(null);
 const [pendingRequest,setPendingRequest] = useState(false);
 const storageKey = `payment-request:${id}`;
 const paymentInProgress = attempt && ["CREATED", "PENDING", "UNKNOWN", "SUCCESS"].includes(attempt.status);
 const handleError = (e: unknown) => {setError(e instanceof BookingError ? e.message : "Connection lost or timed out. Refresh this Booking to recover its status.");setUnauthorized(e instanceof BookingError && e.status === 401);};
 async function refresh() {
  setBusy(true);
  try {
   const reads = await Promise.allSettled([
    readHold(id).then(setResult),
    Promise.all([paymentMethods(),latestPayment(id)]).then(([available, payment]) => {
     setMethods(available.methods);setAttempt(payment.attempt);setPaymentReady(true);
     if(payment.attempt){request.current=null;setPendingRequest(false);try{sessionStorage.removeItem(storageKey);}catch{/* Recovered from the server. */}}
     setMethod(current=>available.methods.includes(current)?current:available.methods[0]||"");
    }),
   ]);
   const failure = reads.find(read => read.status === "rejected");
   if (failure) throw failure.reason;
   setError("");setUnauthorized(false);
  }catch(e){handleError(e);}finally{setBusy(false);}
 }
 async function end() {
  setBusy(true);
  try {setResult(await endHold(id));setError("");}catch(e){handleError(e);}finally{setBusy(false);}
 }
 const observe = useCallback(async () => {
  const payment=await refreshPayment(id).catch(async failure => {
   await readHold(id).then(setResult).catch(() => { /* Keep the last known Booking. */ });
   throw failure;
  });
  setAttempt(payment.attempt);
  setResult(await readHold(id));
 },[id]);
 async function pay() {
  setBusy(true);setError("");
  try {
   request.current ||= savedRequest(storageKey) || {key:crypto.randomUUID(),method};
   setPendingRequest(true);
   try {sessionStorage.setItem(storageKey,JSON.stringify(request.current));}catch { /* Retain the command in memory. */ }
   const current=await startPayment(id,request.current.method,request.current.key);setAttempt(current);
   request.current=null;setPendingRequest(false);try {sessionStorage.removeItem(storageKey);}catch { /* No authority lives in storage. */ }
   setResult(await readHold(id));
  }catch(e){handleError(e);}finally{setBusy(false);}
 }
 async function checkPayment(){
  setBusy(true);
  try {await observe();setError("");}catch(e){handleError(e);}finally{setBusy(false);}
 }
 useEffect(() => {let alive=true;readHold(id).then(value=>{if(alive)setResult(value);}).catch(e=>{
  if(alive){setError(e instanceof BookingError?e.message:"Booking service unavailable. Refresh to recover this Booking.");setUnauthorized(e instanceof BookingError&&e.status===401);}
 });return()=>{alive=false;};},[id]);
 useEffect(()=>{
  let alive=true;
  Promise.all([paymentMethods(),latestPayment(id)]).then(([available,payment])=>{
   if(!alive)return;
   setMethods(available.methods);setMethod(available.methods[0]||"");setAttempt(payment.attempt);setPaymentReady(true);
   if(payment.attempt){request.current=null;setPendingRequest(false);try{sessionStorage.removeItem(storageKey);}catch{/* Server record is authoritative. */}}
   else {
    request.current=savedRequest(storageKey);
    if(request.current){setMethod(request.current.method);setPendingRequest(true);}
   }
  }).catch(e=>{if(alive)setError(e instanceof Error?e.message:"Payment service unavailable. Refresh to recover.");});
  return()=>{alive=false;};
 },[id,storageKey]);
 useEffect(()=>{
  if(!attempt||!["CREATED","PENDING","UNKNOWN"].includes(attempt.status))return;
  let polling=false;
  const timer=window.setInterval(()=>{
   if(polling)return;polling=true;
   observe().then(()=>setError(""),e=>setError(e instanceof Error?e.message:"Payment status unavailable. Try again."))
    .finally(()=>{polling=false;});
  },5000);
  return()=>window.clearInterval(timer);
 },[attempt,observe]);
 return <CustomerBookingPage step={4} className="ticket-checkout-page"><h1>Booking checkout</h1>
  {error&&<p role="alert">{error}</p>}
  {unauthorized&&<a href={`/login?returnTo=${encodeURIComponent(window.location.pathname+window.location.search)}`}>Sign in to recover Booking</a>}
  {result&&<><HoldSummary result={result}/>
   <a href={`/seat-selection?showtime=${encodeURIComponent(result.hold.showtimeId)}`}>Back to seats</a>
   <p>Only the captured seat total is payable. No service fee or concessions are charged.</p>
   {result.hold.status==="CONFIRMED"?<p role="status">Purchase confirmed. <a href="/account?tab=tickets">View Ticket and QR in My Tickets</a></p>:
    result.hold.status==="REVERSAL_PENDING"?<p role="status">Payment received; seats could not be fulfilled. Reversal is being reconciled. Keep this Booking ID.</p>:
    result.hold.status==="REVERSED"?<p role="status">Payment reversal verified. No Ticket was issued.</p>:null}
   {attempt&&<section aria-label="Payment status" className="my-5 rounded border p-4">
    <h2>Payment {attempt.status}</h2><p>Attempt <span data-testid="attempt-id">{attempt.id}</span> · {attempt.provider} {attempt.environment}</p>
    <p>Provider amount: {attempt.providerAmount} {attempt.providerCurrency}</p>
    {attempt.provider==="FAKE"&&attempt.environment==="TEST"&&attempt.checkout?.qrPayload&&["CREATED","PENDING","UNKNOWN"].includes(attempt.status)&&
     <div><p>Test QR · no money transfer</p><QRCodeSVG value={attempt.checkout.qrPayload} title="Fake Payment Attempt QR" size={180}/></div>}
    {attempt.status==="FAILED"&&<p>Payment failed. Retry while the original hold is active.</p>}
    {attempt.status==="UNKNOWN"&&<p>The outcome is uncertain. Check payment status; your original payment is being reconciled.</p>}
    {attempt.checkout?.qrUrl&&["CREATED","PENDING","UNKNOWN"].includes(attempt.status)&&<img className="max-w-64" src={attempt.checkout.qrUrl} alt="Payment Attempt bank transfer QR"/>}
    {attempt.checkout?.redirectUrl?.startsWith("https://www.sandbox.paypal.com/")&&["CREATED","PENDING","UNKNOWN"].includes(attempt.status)&&
     <a href={attempt.checkout.redirectUrl} target="_blank" rel="noreferrer">Open secure PayPal Sandbox checkout</a>}
    <button disabled={busy||unauthorized} onClick={checkPayment}>Check payment status</button>
   </section>}
   {result.hold.status==="HELD"&&(!attempt||attempt.status==="FAILED")&&<section aria-label="Choose payment" className="my-5">
    <label>Payment method <select aria-label="Payment method" value={method} onChange={e=>setMethod(e.target.value)} disabled={busy||!paymentReady||pendingRequest}>
     {methods.map(value=><option key={value} value={value}>{labels[value]||value}</option>)}
    </select></label>
    {paymentReady&&!methods.length&&<p>No payment methods are enabled. Refresh after the service is configured.</p>}
    {pendingRequest&&<p>The previous request may still be processing. Retry the same payment request or refresh this Booking.</p>}
    <button className="booking-primary" disabled={busy||unauthorized||!method||!paymentReady} onClick={pay}>{pendingRequest?"Retry payment request":attempt?.status==="FAILED"?"Retry payment":"Pay captured seat total"}</button>
   </section>}
   {result.hold.status==="HELD" && (paymentInProgress
    ? <p role="status">This Booking stays protected while payment is being reconciled.</p>
    : <button disabled={busy||unauthorized||!paymentReady||pendingRequest} onClick={end}>End Booking</button>)}
  </>}
  <button disabled={busy} onClick={refresh}>Refresh Booking</button>
  <p><a href="/movie-list">Browse movies</a></p>
 </CustomerBookingPage>;
}
