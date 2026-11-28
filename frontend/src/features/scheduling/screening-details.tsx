import {useEffect,useState} from "react";
import {Link} from "react-router-dom";
import SiteHeader from "../../site-header";
import {availabilityLabel,getPublicScreening,ScreeningNotFound,screeningTime,vietnamDate,type PublicScreening} from "../../api/public-showtimes-api";

/** Real-ID handoff. Seat acquisition remains the separate G5 delivery. */
export default function ScreeningDetails({id}:{id:string}){
 const [revision,retry]=useState(0);
 const [state,setState]=useState<{id:string;screening?:PublicScreening;error?:string}>({id:""});
 useEffect(()=>{
  const controller=new AbortController();
  getPublicScreening(id,controller.signal).then(data=>{if(!controller.signal.aborted)setState({id,screening:data.screening});})
   .catch(error=>{if(!controller.signal.aborted)setState({id,error:error instanceof ScreeningNotFound?"This showtime is no longer available.":"Showtime could not be loaded."});});
  return ()=>controller.abort();
 },[id,revision]);
 const row=state.id===id?state.screening:undefined;
 return <div className="min-h-dvh bg-[#f8f5ef]"><SiteHeader currentStep={3} scrolled={false}/><main className="mx-auto max-w-3xl px-6 pt-32 pb-12">
  {!row?<div role={state.id===id&&state.error?"alert":"status"}>{state.id===id&&state.error||"Loading showtime..."}<button onClick={()=>retry(value=>value+1)}>Try again</button><Link to="/movie-list">Browse movies</Link></div>:<section data-screening-id={row.id}>
   <h1>{row.movieTitle}</h1><p>{row.locationName} · {row.cinemaName} · {row.hallName}</p><p>{screeningTime(row.startsAt)} (Vietnam time)</p>
   <p>{row.basePrice} {row.currency} / seat</p><p role="status">{availabilityLabel(row.availability)}</p>
   <p>Online seat booking is currently unavailable. No seats have been reserved.</p>
   <button disabled>Reserve seats</button><p><Link to={`/movie-showtime?movie=${encodeURIComponent(row.movieId)}&on=${vietnamDate(new Date(row.startsAt))}&locationId=${row.locationId}&cinemaId=${row.cinemaId}`}>Change showtime</Link></p>
  </section>}
 </main></div>;
}
