import {useEffect,useState} from "react";
import {Link,useSearchParams} from "react-router-dom";
import {getLocations,type VenueLocation,type VenueCinema} from "../../api/venue-api";
import {availabilityLabel,getPublicShowtimes,screeningPath,screeningTime,vietnamDate,type ScreeningPage,type PublicScreening} from "../../api/public-showtimes-api";

function nextDate(value:string,offset:number){
 const date=new Date(`${value}T00:00:00+07:00`);
 if(!Number.isFinite(date.getTime()))return vietnamDate();
 date.setUTCDate(date.getUTCDate()+offset);return vietnamDate(date);
}
const timeLabel=(value:string)=>new Intl.DateTimeFormat("en-GB",{timeZone:"Asia/Ho_Chi_Minh",hour:"2-digit",minute:"2-digit"}).format(new Date(value));

export default function PublicShowtimes({movieId}:{movieId:string}){
 const [params,setParams]=useSearchParams();
 const locationId=params.get("locationId")||"",cinemaId=params.get("cinemaId")||"",on=params.get("on")||vietnamDate();
 const [dateAnchor,setDateAnchor]=useState(on);
 const dateStart=on>=dateAnchor&&on<=nextDate(dateAnchor,4)?dateAnchor:on;
 const dates=Array.from({length:5},(_,offset)=>nextDate(dateStart,offset));
 const rawPage=Number(params.get("page")||0),page=Number.isSafeInteger(rawPage)&&rawPage>=0?rawPage:0;
 const key=JSON.stringify([movieId,locationId,cinemaId,on,page]);
 const [revision,retry]=useState(0);
 const [state,setState]=useState<{key:string;data?:ScreeningPage;error?:string}>({key:""});
 const [places,setPlaces]=useState<{locations:VenueLocation[];cinemas:VenueCinema[];error?:string}>({locations:[],cinemas:[]});
 useEffect(()=>{
  const controller=new AbortController();
  Promise.all([getLocations(controller.signal),fetch("/api/v1/cinemas",{signal:controller.signal,cache:"no-store"}).then(response=>{if(!response.ok)throw new Error();return response.json() as Promise<VenueCinema[]>;})])
   .then(([locations,cinemas])=>{if(!controller.signal.aborted)setPlaces({locations,cinemas});})
   .catch(()=>{if(!controller.signal.aborted)setPlaces({locations:[],cinemas:[],error:"Venue filters could not be loaded."});});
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
  if(name==="locationId")next.delete("cinemaId");setParams(next);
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
   <label>Location <select aria-label="Showtime Location" value={locationId} onChange={event=>change("locationId",event.target.value)}><option value="">All locations</option>{places.locations.map(place=><option key={place.id} value={place.id}>{place.name}</option>)}</select></label>
   <label>Cinema <select aria-label="Showtime Cinema" value={cinemaId} onChange={event=>change("cinemaId",event.target.value)}><option value="">All cinemas</option>{places.cinemas.filter(place=>!locationId||place.locationId===locationId).map(place=><option key={place.id} value={place.id}>{place.name}</option>)}</select></label>
   <label>Date <input aria-label="Showtime date" type="date" value={on} onChange={event=>{setDateAnchor(event.target.value);change("on",event.target.value);}} /></label>
   <button type="button" onClick={()=>retry(value=>value+1)}>Refresh showtimes</button>
  </div>
  {places.error&&<p role="alert">{places.error}</p>}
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
