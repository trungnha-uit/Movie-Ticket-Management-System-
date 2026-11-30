import { useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { CatalogNotFound, getMovie } from "./api/catalog-api";
import type { AdminMovie } from "./api/admin-api";
import CustomerBookingPage from "./shared/customer-booking-page";
import BookingRecovery from "./shared/booking-recovery";
import ErrorPage from "./shared/error-page";
import PublicShowtimes from "./features/scheduling/public-showtimes";
import "./movie-showtime.css";

export default function MovieShowtime() {
 const [params] = useSearchParams();
 const id = params.get("movie");
 const [revision,setRevision] = useState(0);
 const [state,setState] = useState<{id:string|null;movie?:AdminMovie;error?:string;missing?:boolean}>({id:null});
 useEffect(()=>{
  if (!id) return;
  const controller = new AbortController();
  getMovie(id,controller.signal).then(movie=>{if(!controller.signal.aborted)setState({id,movie});})
   .catch(error=>{if(!controller.signal.aborted)setState({id,missing:error instanceof CatalogNotFound,error:error instanceof CatalogNotFound?undefined:"Movie details could not be loaded."});});
  return ()=>controller.abort();
 },[id,revision]);
 if (!id) return <BookingRecovery params={params} />;
 if (state.id===id && state.missing) return <ErrorPage status={404} />;
 const movie = state.id===id ? state.movie : undefined;
 return <CustomerBookingPage step={2} className="showtime-page">
   {!movie ? <div role={state.error?"alert":"status"}>{state.error || "Loading movie..."}{state.error && <button onClick={()=>setRevision(value=>value+1)}>Try again</button>}</div> : <>
    <section className="showtime-hero" aria-label="Movie introduction">
     <div><small>IN THEATERS</small><h1>{movie.title}</h1></div>
    </section>
    <div className="showtime-content">
     <aside className="showtime-movie" aria-label="Movie details">
      <img src={movie.posterUrl} alt={`${movie.title} poster`} />
      <dl><div><dt>Rating</dt><dd>{movie.ageRating}</dd></div>
       <div><dt>Runtime</dt><dd>{Math.floor(movie.durationMinutes/60)}h {movie.durationMinutes%60}m ({movie.durationMinutes} Min)</dd></div>
       {movie.releaseDate && <div><dt>Release date</dt><dd>{movie.releaseDate}</dd></div>}
      </dl>
     </aside>
     <div className="showtime-details">
      <section className="showtime-synopsis"><h2>The Synopsis</h2><p>{movie.description}</p></section>
      <PublicShowtimes key={movie.id} movieId={movie.id} />
     </div>
    </div>
   </>}
 </CustomerBookingPage>;
}
