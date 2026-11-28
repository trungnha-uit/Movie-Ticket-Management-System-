import { useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { CatalogNotFound, getMovie } from "./api/catalog-api";
import type { AdminMovie } from "./api/admin-api";
import SiteHeader from "./site-header";
import BookingRecovery from "./shared/booking-recovery";
import ErrorPage from "./shared/error-page";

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
 return <div className="showtime-page min-h-dvh bg-[#f7f4ed] text-[#171717]">
  <SiteHeader currentStep={2} scrolled={false} />
  <main className="mx-auto max-w-6xl px-6 pb-16 pt-32">
   {!movie ? <div role={state.error?"alert":"status"}>{state.error || "Loading movie..."}{state.error && <button onClick={()=>setRevision(value=>value+1)}>Try again</button>}</div> : <>
    <section className="showtime-hero grid gap-10 md:grid-cols-[260px_1fr]">
     <img className="w-full max-w-72 rounded-lg" src={movie.posterUrl} alt={`${movie.title} poster`} />
     <div><h1 className="text-4xl font-normal">{movie.title}</h1><p>{movie.genres.join(" / ")}</p>
      <dl><dt>Runtime</dt><dd>{movie.durationMinutes} minutes</dd><dt>Age rating</dt><dd>{movie.ageRating}</dd>{movie.releaseDate && <><dt>Release date</dt><dd>{movie.releaseDate}</dd></>}</dl>
      <h2>The Synopsis</h2><p className="whitespace-pre-wrap leading-7">{movie.description}</p>
      <section aria-label="Showtimes"><h2>Showtimes</h2><p>Showtimes are not available here yet.</p><a href="/movie-list">Browse all films</a></section>
     </div>
    </section>
   </>}
  </main>
 </div>;
}
