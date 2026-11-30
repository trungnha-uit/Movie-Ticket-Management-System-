import {useEffect,useState} from "react";
import {Link,useSearchParams} from "react-router-dom";
import {type VenueCinema} from "../../api/venue-api";
import {locationEvent,readLocation} from "../../api/venue-selection";
import {availabilityLabel,getPublicShowtimes,screeningPath,screeningTime,vietnamDate,type ScreeningPage,type PublicScreening} from "../../api/public-showtimes-api";

function nextDate(value:string,offset:number){
 const date=new Date(`${value}T00:00:00+07:00`);
 if(!Number.isFinite(date.getTime()))return vietnamDate();
 date.setUTCDate(date.getUTCDate()+offset);return vietnamDate(date);
}
const timeLabel=(value:string)=>new Intl.DateTimeFormat("en-GB",{timeZone:"Asia/Ho_Chi_Minh",hour:"2-digit",minute:"2-digit"}).format(new Date(value));

export default function PublicShowtimes({movieId}:{movieId:string}){
 const [params,setParams]=useSearchParams();
 const [today,setToday]=useState(()=>vietnamDate());
 const locationId=params.get("locationId")??readLocation(),cinemaId=params.get("cinemaId")||"";
 const requestedDate=params.get("on")||today;
 const on=/^\d{4}-\d{2}-\d{2}$/.test(requestedDate)&&nextDate(requestedDate,0)===requestedDate&&requestedDate>=today?requestedDate:today;
 const [dateAnchor,setDateAnchor]=useState(on);
 const safeAnchor=dateAnchor>=today?dateAnchor:today;
 const dateStart=on>=safeAnchor&&on<=nextDate(safeAnchor,4)?safeAnchor:on;
 const dates=Array.from({length:5},(_,offset)=>nextDate(dateStart,offset));
 const rawPage=Number(params.get("page")||0),page=on===requestedDate&&Number.isSafeInteger(rawPage)&&rawPage>=0?rawPage:0;
 const key=JSON.stringify([movieId,locationId,cinemaId,on,page]);
 const [revision,retry]=useState(0);
 const [state,setState]=useState<{key:string;data?:ScreeningPage;error?:string}>({key:""});
 const [places,setPlaces]=useState<{cinemas:VenueCinema[];error?:string}>({cinemas:[]});
 useEffect(()=>{
  const updateDay=()=>setToday(vietnamDate());
  const timer=window.setInterval(updateDay,60000);
  document.addEventListener("visibilitychange",updateDay);
  return()=>{window.clearInterval(timer);document.removeEventListener("visibilitychange",updateDay);};
 },[]);
 useEffect(()=>{
  if(on===requestedDate)return;
  setParams(previous=>{const next=new URLSearchParams(previous);next.set("on",on);next.delete("page");return next;},{replace:true});
 },[on,requestedDate,setParams]);
 useEffect(()=>{
  const changed=(event:Event)=>{
   const value=(event as CustomEvent<string>).detail;
   setParams(previous=>{const next=new URLSearchParams(previous);if(value)next.set("locationId",value);else next.delete("locationId");next.delete("cinemaId");next.delete("page");return next;});
  };
  window.addEventListener(locationEvent,changed);
  return()=>window.removeEventListener(locationEvent,changed);
 },[setParams]);
 useEffect(()=>{
  const controller=new AbortController();
  fetch("/api/v1/cinemas",{signal:controller.signal,cache:"no-store"}).then(response=>{if(!response.ok)throw new Error();return response.json() as Promise<VenueCinema[]>;})
   .then(cinemas=>{if(!controller.signal.aborted)setPlaces({cinemas});})
   .catch(()=>{if(!controller.signal.aborted)setPlaces({cinemas:[],error:"Cinemas could not be loaded."});});
  return ()=>controller.abort();
 },[revision]);
 useEffect(()=>{
  const controller=new AbortController();
  getPublicShowtimes(movieId,{locationId,cinemaId,on,page},controller.signal)
   .then(data=>{if(!controller.signal.aborted)setState({key,data});})
   .catch(error=>{if(!controller.signal.aborted)setState({key,error:error instanceof Error?error.message:"Showtimes could not be loaded."});});
  return ()=>controller.abort();
 },[movieId,locationId,cinemaId,on,page,key,revision]);
 const change=(name:string,value:string)=>{
  const next=new URLSearchParams(params);next.delete("page");
  if(value)next.set(name,value);else next.delete(name);
  setParams(next);
 };
 const current=state.key===key?state:undefined;
 const groups=new Map<string,PublicScreening[]>();
 for(const row of current?.data?.items||[]){
  const group=JSON.stringify([row.cinemaId,row.hallId,row.basePrice,row.currency]);
  groups.set(group,[...(groups.get(group)||[]),row]);
 }
 return <section aria-label="Showtimes" className="showtime-booking">
  <div className="showtime-dates"><h2>1. Select Date</h2>
   <div className="date-options" aria-label="Showtime dates">{dates.map(date=><button key={date} type="button" aria-label={`Showtimes on ${date}`} aria-pressed={date===on} className={date===on?"selected":""} onClick={()=>{setDateAnchor(dateStart);change("on",date);}}>
    <small>{new Intl.DateTimeFormat("en-US",{timeZone:"Asia/Ho_Chi_Minh",weekday:"short"}).format(new Date(`${date}T00:00:00+07:00`)).toUpperCase()}</small><span>{date.slice(-2)}</span>
   </button>)}</div>
  </div>
  <h2>2. Choose Experience &amp; Showtime</h2>
  <div className="showtime-filters">
   <select aria-label="Showtime Cinema" value={cinemaId} onChange={event=>change("cinemaId",event.target.value)}><option value="">All cinemas</option>{places.cinemas.filter(place=>!locationId||place.locationId===locationId).map(place=><option key={place.id} value={place.id}>{place.name}</option>)}</select>
  </div>
  {places.error&&<p role="alert">{places.error} <button onClick={()=>retry(value=>value+1)}>Retry cinemas</button></p>}
  {current?.error?<p role="alert">{current.error} <button onClick={()=>retry(value=>value+1)}>Try again</button></p>:!current?.data?<p role="status">Loading showtimes...</p>:<>
   {!current.data.items.length&&<p role="status">No upcoming showtimes match these filters.</p>}
   <ul className="showtime-list">{[...groups].map(([key,rows])=><li key={key} className="cinema-showtimes">
    <div className="cinema-heading"><div><h3>{rows[0].cinemaName} · {rows[0].hallName}</h3><p>{rows[0].locationName}</p></div><strong>{new Intl.NumberFormat("vi-VN").format(Number(rows[0].basePrice))} {rows[0].currency}</strong></div>
    <div className="time-options">{rows.map(row=><div key={row.id} data-public-showtime-id={row.id}>
     {row.availability.status==="AVAILABLE"?<Link className="booking-action" aria-label={`Choose seats · ${screeningTime(row.startsAt)}`} to={screeningPath(row.id)}><time dateTime={row.startsAt}>{timeLabel(row.startsAt)}</time></Link>:<button type="button" disabled>{timeLabel(row.startsAt)}</button>}
     <small role="status">{availabilityLabel(row.availability)}</small>
     <span className="showtime-full-date">{screeningTime(row.startsAt)}</span>
    </div>)}</div>
   </li>)}</ul>
   <nav aria-label="Showtime pages" className="flex gap-4"><button disabled={page===0} onClick={()=>change("page",String(page-1))}>Previous</button><span>Page {page+1}</span><button disabled={(page+1)*current.data.size>=current.data.total} onClick={()=>change("page",String(page+1))}>Next</button></nav>
   <p className="showtime-note">Dates and times are in Vietnam (UTC+07:00). Availability can change. Choosing a showtime does not reserve seats.</p>
  </>}
 </section>;
}
