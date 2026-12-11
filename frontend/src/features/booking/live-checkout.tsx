import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import { ArrowLeft, CreditCard, FlaskConical, Landmark, ShieldCheck } from "lucide-react";
import { BookingError, endHold, openBookingDetail, readHold, updateConcessions, type CheckoutResult } from "../../api/seat-holds-api";
import { Link, useNavigate } from "react-router-dom";
import { demoConcessions } from "../../demo-movie-data";
import { screeningTime } from "../../api/public-showtimes-api";
import { HoldTimer } from "./live-seat-selection";
import CustomerBookingPage from "../../shared/customer-booking-page";
import { QRCodeSVG } from "qrcode.react";
import { latestPayment, paymentMethods, refreshPayment, startPayment, type PaymentAttempt } from "../../api/payments-api";
import "./live-checkout.css";

const paymentOptions = new Map([
 ["BANK_TRANSFER", { label: "Bank transfer", detail: "SePay Test · Scan the transfer QR", icon: Landmark }],
 ["CARD", { label: "Credit or debit card", detail: "PayPal Sandbox · Hosted checkout", icon: CreditCard }],
 ["FAKE", { label: "Fake payment", detail: "Test only", icon: FlaskConical }],
]);

const money = (value: number, currency: string) => new Intl.NumberFormat("vi-VN", { style: "currency", currency }).format(value);

function CheckoutSummaryCard({ result, total, children }: { result: CheckoutResult; total: string; children: ReactNode }) {
 const { hold, summary } = result;
 const count = hold.seatIds.length;
 const concessions = hold.concessions ?? [];
 const seatTotal = Number(hold.total) - concessions.reduce((sum, item) => sum + item.price * item.quantity, 0);

 return <aside className="live-checkout-summary" aria-labelledby="checkout-summary-title">
  <h2 id="checkout-summary-title">Booking Summary</h2>
  <div className="live-checkout-screening">
   {summary && <>
    <h3>{summary.movieTitle}</h3>
    <p>{summary.cinema} · {summary.hall}</p>
    <dl>
     <dt>Showtime</dt><dd><time dateTime={summary.startsAt}>{screeningTime(summary.startsAt)}</time></dd>
     <dt>Seats</dt><dd>{summary.seatLabels.join(", ")}</dd>
    </dl>
   </>}
   <section className="live-checkout-hold" aria-label="Booking hold">
    <p><strong>{hold.status}</strong> · Booking reference</p>
    <p className="live-checkout-reference">{hold.id}</p>
    {hold.status === "HELD" && <HoldTimer result={result} />}
   </section>
  </div>
  <dl className="live-checkout-totals">
   <div><dt>{count} × {count === 1 ? "Ticket" : "Tickets"}</dt><dd>{money(seatTotal, hold.currency)}</dd></div>
   {concessions.map(item => <div key={item.id}><dt>{item.quantity} × {item.name}</dt><dd>{money(item.price * item.quantity, hold.currency)}</dd></div>)}
   <div className="live-checkout-total"><dt>Total Bill</dt><dd>{total}</dd></div>
  </dl>
  {children}
 </aside>;
}
type PaymentRequest = { key: string; method: string; concessionsRevision?: number };
function savedRequest(name: string): PaymentRequest | null {
 try {
  const raw=sessionStorage.getItem(name);if(!raw)return null;
  const value=JSON.parse(raw);
  return typeof value.key==="string"&&typeof value.method==="string"?value:null;
 }catch{return null;}
}

export default function LiveCheckout({ id }: { id: string }) {
 const navigate = useNavigate();
 const [result,setResult] = useState<CheckoutResult>();
 const [error,setError] = useState("");
 const [unauthorized,setUnauthorized] = useState(false);
 const [busy,setBusy] = useState(false);
 const [attempt,setAttempt] = useState<PaymentAttempt | null>(null);
 const [methods,setMethods] = useState<string[]>([]);
 const [method,setMethod] = useState("");
 const [paymentReady,setPaymentReady] = useState(false);
 const request = useRef<PaymentRequest | null>(null);
 const [pendingRequest,setPendingRequest] = useState(false);
 const [quoteUncertain, setQuoteUncertain] = useState(false);
 const storageKey = `payment-request:${id}`;
 const paymentInProgress = attempt && ["CREATED", "PENDING", "UNKNOWN", "SUCCESS"].includes(attempt.status);
 const handleError = (e: unknown) => {setError(e instanceof BookingError ? e.message : "Connection lost or timed out. Refresh this Booking to recover its status.");setUnauthorized(e instanceof BookingError && e.status === 401);};
 async function refresh() {
  setBusy(true);
  try {
   const reads = await Promise.allSettled([
    openBookingDetail(id).then(value => { setResult(value); setQuoteUncertain(false); }),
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
  try {
   const ended = await endHold(id);
   setResult(current => ({ ...ended, summary: current?.summary }));
   setError("");
  }catch(e){handleError(e);}finally{setBusy(false);}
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
   request.current ||= savedRequest(storageKey) || {key:crypto.randomUUID(),method,concessionsRevision:result?.hold.concessionsRevision ?? 0};
   setPendingRequest(true);
   try {sessionStorage.setItem(storageKey,JSON.stringify(request.current));}catch { /* Retain the command in memory. */ }
   const current=await startPayment(id,request.current.method,request.current.key,request.current.concessionsRevision);setAttempt(current);
   request.current=null;setPendingRequest(false);try {sessionStorage.removeItem(storageKey);}catch { /* No authority lives in storage. */ }
   setResult(await readHold(id));
  }catch(e){
   if (e instanceof BookingError && e.status === 409) {
    request.current=null;setPendingRequest(false);setQuoteUncertain(true);
    try { sessionStorage.removeItem(storageKey); } catch { /* Refresh the server quote before trying again. */ }
   }
   handleError(e);
  }finally{setBusy(false);}
 }
 async function changeConcession(itemId: string, quantity: number) {
  if (!result || busy || attempt || pendingRequest || quoteUncertain) return;
  const items = (result.hold.concessions ?? []).filter(item => item.id !== itemId).map(({ id, quantity }) => ({ id, quantity }));
  if (quantity) items.push({ id: itemId, quantity });
  setBusy(true); setError("");
  try { setResult(await updateConcessions(id, result.hold.concessionsRevision ?? 0, items)); }
  catch (failure) { setQuoteUncertain(true); handleError(failure); }
  finally { setBusy(false); }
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
 const held = result?.hold.status === "HELD";
 const canChoose = held && (!attempt || attempt.status === "FAILED");
 const showProviderCheckout = attempt && ["CREATED", "PENDING", "UNKNOWN"].includes(attempt.status);
 const total = result ? money(Number(result.hold.total), result.hold.currency) : "";
 const seatSelectionHref = result && `/seat-selection?showtime=${encodeURIComponent(result.hold.showtimeId)}`;
 const showtimeHref = result?.summary && `/movie-showtime?movie=${encodeURIComponent(result.summary.movieId)}`;

 return <CustomerBookingPage step={4} className="live-checkout-page" showtimeHref={showtimeHref} seatSelectionHref={seatSelectionHref}>
  <div className="live-checkout-layout">
   <div className="live-checkout-payment">
    {held && result.summary?.concessionMenu?.length ? <section className="live-checkout-concessions" aria-labelledby="live-concessions-title">
     <h2 id="live-concessions-title">Concession Upgrades</h2>
     <p>Pick up your order when you check in at the cinema.</p>
     <div className="live-concession-grid">
      {result.summary.concessionMenu.map(item => {
       const visual = demoConcessions.find(entry => entry.id === item.id);
       const quantity = result.hold.concessions?.find(line => line.id === item.id)?.quantity ?? 0;
       const locked = busy || unauthorized || !!attempt || pendingRequest || quoteUncertain;
       return <article key={item.id} className="live-concession-card">
        {visual && <img src={visual.image} alt="" />}
        <div><h3>{item.name}</h3>{visual && <p>{visual.description}</p>}<strong>{money(item.price, result.hold.currency)}</strong></div>
        {quantity ? <div className="live-concession-quantity">
         <button type="button" aria-label={`Remove one ${item.name}`} disabled={locked} onClick={() => changeConcession(item.id, quantity - 1)}>−</button>
         <output aria-label={`${item.name} quantity`}>{quantity}</output>
         <button type="button" aria-label={`Add one ${item.name}`} disabled={locked || quantity >= 10} onClick={() => changeConcession(item.id, quantity + 1)}>+</button>
        </div> : <button type="button" aria-label={`Add ${item.name}`} disabled={locked} onClick={() => changeConcession(item.id, 1)}>Add</button>}
       </article>;
      })}
     </div>
    </section> : null}
    <h1>Secure Payment</h1>
    {error && <p role="alert">{error}</p>}
    {unauthorized && <a href={`/login?returnTo=${encodeURIComponent(window.location.pathname + window.location.search)}`}>Sign in to recover Booking</a>}
    {!result && !error && <p role="status">Loading Booking…</p>}
    {result?.hold.status === "CONFIRMED" && <p role="status">Purchase confirmed. <Link to="/account?tab=tickets">View Ticket and QR in My Tickets</Link></p>}
    {result?.hold.status === "REVERSAL_PENDING" && <p role="status">Payment received. Your seats could not be fulfilled and the reversal is being reconciled. Keep your Booking reference.</p>}
    {result?.hold.status === "REVERSED" && <p role="status">Payment reversal verified. No Ticket was issued.</p>}
    {result?.hold.status === "EXPIRED" && <p role="status">Your seat hold expired.</p>}
    {result?.hold.status === "CANCELLED" && <p role="status">Your Booking was cancelled.</p>}
    {result && attempt && <section className="live-checkout-attempt" aria-label="Payment status">
     <h2>Payment {attempt.status}</h2>
     <p>Attempt <span data-testid="attempt-id">{attempt.id}</span> · {attempt.provider} {attempt.environment}</p>
     <p>Provider amount: {attempt.providerAmount} {attempt.providerCurrency}</p>
     {showProviderCheckout && attempt.provider === "FAKE" && attempt.environment === "TEST" && attempt.checkout?.qrPayload &&
      <div><p>Test QR · no money transfer</p><QRCodeSVG value={attempt.checkout.qrPayload} title="Fake Payment Attempt QR" size={180} /></div>}
     {attempt.status === "FAILED" && <p>Payment failed. Retry while the original hold is active.</p>}
     {attempt.status === "UNKNOWN" && <p>The outcome is uncertain. Check payment status while your original payment is being reconciled.</p>}
     {showProviderCheckout && attempt.checkout?.qrUrl && <img src={attempt.checkout.qrUrl} alt="Payment Attempt bank transfer QR" />}
     {showProviderCheckout && attempt.checkout?.redirectUrl?.startsWith("https://www.sandbox.paypal.com/") &&
      <p><a href={attempt.checkout.redirectUrl} target="_blank" rel="noreferrer">Open secure PayPal Sandbox checkout</a></p>}
     <button type="button" disabled={busy || unauthorized} onClick={checkPayment}>Check payment status</button>
    </section>}
    {canChoose && <>
     {methods.length > 0 && <fieldset className="live-checkout-methods" disabled={busy || unauthorized || !paymentReady || pendingRequest}>
      <legend>Payment method</legend>
      {methods.map(value => {
       const option = paymentOptions.get(value);
       const Icon = option?.icon ?? ShieldCheck;
       return <label key={value} className="live-checkout-method">
        <input type="radio" name="paymentMethod" value={value} checked={method === value} onChange={() => setMethod(value)} />
        <Icon size={24} aria-hidden="true" />
        <span><strong>{option?.label ?? value}</strong>{option && <small>{option.detail}</small>}</span>
       </label>;
      })}
     </fieldset>}
     {paymentReady && methods.length === 0 && <p role="status">No payment methods are enabled. Refresh Booking to check again.</p>}
     {pendingRequest && <p role="status">The previous request may still be processing. Retry the same payment request or refresh this Booking.</p>}
     {methods.length > 0 && <p className="live-checkout-provider-note"><ShieldCheck size={20} aria-hidden="true" /> Payment details are handled by the payment provider.</p>}
    </>}
    {held && paymentInProgress && <p role="status">This Booking stays protected while payment is being reconciled.</p>}
   </div>
   {result && <CheckoutSummaryCard result={result} total={total}>
    {canChoose && <button type="button" className="booking-primary" disabled={busy || unauthorized || !method || !paymentReady || quoteUncertain} onClick={pay}>
     {pendingRequest ? "Retry payment request" : attempt?.status === "FAILED" ? "Retry payment" : `Purchase Tickets · ${total}`}
    </button>}
   </CheckoutSummaryCard>}
  </div>
  <div className="live-checkout-actions">
   {seatSelectionHref && <button type="button" onClick={() => navigate(seatSelectionHref)}><ArrowLeft size={16} aria-hidden="true" /> Back to seat selection</button>}
   <button type="button" disabled={busy} onClick={refresh}>Refresh Booking</button>
   {held && !paymentInProgress && <button type="button" disabled={busy || unauthorized || !paymentReady || pendingRequest} onClick={end}>End Booking</button>}
   {!seatSelectionHref && <button type="button" onClick={() => navigate("/movie-list")}>Browse movies</button>}
  </div>
 </CustomerBookingPage>;
}
