import {useEffect,useState} from "react";
import {Link,useSearchParams} from "react-router-dom";
import {getLocations,type VenueLocation,type VenueCinema} from "../../api/venue-api";
import {availabilityLabel,getPublicShowtimes,screeningPath,screeningTime,vietnamDate,type ScreeningPage} from "../../api/public-showtimes-api";

export default function PublicShowtimes({movieId}:{movieId:string}){
 const [params,setParams]=useSearchParams();
 const locationId=params.get("locationId")||"",cinemaId=params.get("cinemaId")||"",on=params.get("on")||vietnamDate();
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
 return <section aria-label="Showtimes" className="mt-10">
  <h2>Showtimes</h2><p>Dates and times are in Vietnam (UTC+07:00).</p>
  <div className="showtime-filters flex flex-wrap gap-4 mb-5">
   <label>Location <select aria-label="Showtime Location" value={locationId} onChange={event=>change("locationId",event.target.value)}><option value="">All locations</option>{places.locations.map(place=><option key={place.id} value={place.id}>{place.name}</option>)}</select></label>
   <label>Cinema <select aria-label="Showtime Cinema" value={cinemaId} onChange={event=>change("cinemaId",event.target.value)}><option value="">All cinemas</option>{places.cinemas.filter(place=>!locationId||place.locationId===locationId).map(place=><option key={place.id} value={place.id}>{place.name}</option>)}</select></label>
   <label>Date <input aria-label="Showtime date" type="date" value={on} onChange={event=>change("on",event.target.value)} /></label>
   <button type="button" onClick={()=>retry(value=>value+1)}>Refresh showtimes</button>
  </div>
  {places.error&&<p role="alert">{places.error}</p>}
  {current?.error?<p role="alert">{current.error} <button onClick={()=>retry(value=>value+1)}>Try again</button></p>:!current?.data?<p role="status">Loading showtimes...</p>:<>
   {!current.data.items.length&&<p role="status">No upcoming showtimes match these filters.</p>}
   <ul className="list-none p-0 space-y-4">{current.data.items.map(row=><li key={row.id} data-public-showtime-id={row.id} className="rounded border border-[#ded7cd] p-4">
    <h3>{row.cinemaName} · {row.hallName}</h3><p>{row.locationName} · {screeningTime(row.startsAt)}</p>
    <p>{row.basePrice} {row.currency} / seat</p><p role="status">{availabilityLabel(row.availability)}</p>
    {row.availability.status==="AVAILABLE"?<Link className="booking-action" to={screeningPath(row.id)}>Choose seats</Link>:<button type="button" disabled>{availabilityLabel(row.availability)}</button>}
   </li>)}</ul>
   <nav aria-label="Showtime pages" className="flex gap-4"><button disabled={page===0} onClick={()=>change("page",String(page-1))}>Previous</button><span>Page {page+1}</span><button disabled={(page+1)*current.data.size>=current.data.total} onClick={()=>change("page",String(page+1))}>Next</button></nav>
   <p>Availability can change. Choosing a showtime does not reserve seats.</p>
  </>}
 </section>;
}
