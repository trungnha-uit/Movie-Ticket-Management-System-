import {useEffect,useState,type ReactNode} from "react";
import {AdminAccessError,AdminRequestError,getAdminMovies,type AdminMovie,type AdminPage} from "../../api/admin-api";
import {getVenues,type VenueSnapshot} from "../../api/venue-api";
import {getAdminShowtimes,saveShowtime,removeShowtime,vietnamInput,vietnamTime,type Showtime} from "../../api/showtimes-api";
import {useAdminDataStore} from "./admin-data";
import {adminPrimaryAction} from "./admin-action-styles";

const input="mt-1 box-border w-full rounded-lg border border-solid border-[#dce3e9] bg-white p-3 text-sm";
const button="rounded-lg border border-solid border-[#dce3e9] bg-white px-4 py-2 text-sm disabled:opacity-40";
const empty={movieId:"",locationId:"",cinemaId:"",hallId:"",start:"",price:"",status:"DRAFT"};
function Field({label,children}:{label:string;children:ReactNode}){return <label className="block text-xs font-semibold">{label}{children}</label>;}

export default function AdminShowtimes(){
 const store=useAdminDataStore();
 const [venues,setVenues]=useState<VenueSnapshot>();
 const [movies,setMovies]=useState<AdminMovie[]>([]);
 const [movieSearch,setMovieSearch]=useState("");
 const [page,setPage]=useState(0);
 const [on,setOn]=useState("");
 const [cinemaFilter,setCinemaFilter]=useState("");
 const [data,setData]=useState<AdminPage<Showtime>>();
 const [revision,setRevision]=useState(0);
 const [editing,setEditing]=useState<Showtime|null>(null);
 const [removing,setRemoving]=useState<Showtime|null>(null);
 const [form,setForm]=useState(empty);
 const [saving,setSaving]=useState(false);
 const [error,setError]=useState("");
 const [notice,setNotice]=useState("");
 useEffect(()=>{
  const controller=new AbortController();
  Promise.all([getVenues(controller.signal),getAdminShowtimes({page,on,cinemaId:cinemaFilter},controller.signal)])
   .then(([hierarchy,rows])=>{if(!controller.signal.aborted){setVenues(hierarchy);setData(rows);}})
   .catch(failure=>{if(!controller.signal.aborted){if(failure instanceof AdminAccessError)store.deny(failure);else setError(failure instanceof Error?failure.message:"Showtimes unavailable.");}});
  return ()=>controller.abort();
 },[page,on,cinemaFilter,revision,store]);
 useEffect(()=>{
  const controller=new AbortController();
  getAdminMovies(0,movieSearch,controller.signal).then(page=>{if(!controller.signal.aborted)setMovies(page.items);})
   .catch(failure=>{if(!controller.signal.aborted){if(failure instanceof AdminAccessError)store.deny(failure);else setError("Movie choices could not be loaded. Change the search or retry.");}});
  return ()=>controller.abort();
 },[movieSearch,revision,store]);
 function reset(){setEditing(null);setForm(empty);}
 function edit(row:Showtime){setEditing(row);setNotice("");setError("");setForm({movieId:row.movieId,locationId:row.locationId,cinemaId:row.cinemaId,hallId:row.hallId,start:vietnamInput(row.startsAt),price:row.basePrice,status:row.status});}
 async function mutate(action:()=>Promise<Showtime>){
  if(saving)return;setSaving(true);setError("");setNotice("");
  try{const result=await action();reset();setRemoving(null);setNotice(`Showtime ${result.status.toLowerCase()} saved.`);setRevision(value=>value+1);store.movieCreated();}
  catch(failure){
   if(failure instanceof AdminAccessError)store.deny(failure);
   else {
    let message=failure instanceof Error?failure.message:"Showtime could not be saved.";
    if(failure instanceof AdminRequestError&&Array.isArray(failure.details.conflicts)){
     for(const conflict of failure.details.conflicts)if(typeof conflict.startsAt==="string"&&typeof conflict.bufferEndsAt==="string")message+=` Conflict: ${vietnamTime(conflict.startsAt)} through ${vietnamTime(conflict.bufferEndsAt)} (including buffer).`;
    }
    setError(message);
   }
  }
  finally{setSaving(false);}
 }
 return <div className="space-y-6"><h1 className="text-2xl font-semibold">Showtime management</h1><p className="text-sm">All times use Vietnam (Asia/Ho_Chi_Minh, UTC+07:00). Prices are VND.</p>
  {error&&<div role="alert" className="rounded-lg bg-red-50 p-4 text-sm text-red-700">{error}<button className={button} onClick={()=>{setError("");setRevision(value=>value+1);}}>Reload data</button></div>}
  {notice&&<p role="status" className="text-emerald-700">{notice}</p>}
  <section className="rounded-xl bg-white p-5"><h2 className="mb-4 text-lg">{editing?"Edit Showtime":"Create Showtime"}</h2>
   <form id="showtime-form" onSubmit={event=>{event.preventDefault();void mutate(()=>saveShowtime(editing?.id,{movieId:form.movieId,locationId:form.locationId,cinemaId:form.cinemaId,hallId:form.hallId,startsAt:form.start+(form.start.length===16?":00":"")+"+07:00",basePrice:form.price,status:form.status,expectedVersion:editing?.version}));}}>
    <fieldset disabled={saving||!venues} className="m-0 grid min-w-0 gap-4 border-0 p-0 md:grid-cols-2 xl:grid-cols-3">
     <Field label="Search Movie choices"><input className={input} type="search" value={movieSearch} onChange={e=>setMovieSearch(e.target.value)} maxLength={200} placeholder="Search title or slug"/></Field>
     <Field label="Movie"><select id="showtime-movie" className={input} required value={form.movieId} onChange={e=>setForm({...form,movieId:e.target.value})}><option value="">Select Movie</option>{editing&&!movies.some(m=>m.id===editing.movieId)&&<option value={editing.movieId}>{editing.movieTitle}</option>}{movies.map(m=><option key={m.id} value={m.id} disabled={m.status!=="ACTIVE"}>{m.title}{m.status!=="ACTIVE"?" (archived)":""}</option>)}</select></Field>
     <Field label="Location"><select id="showtime-location" className={input} required value={form.locationId} onChange={e=>setForm({...form,locationId:e.target.value,cinemaId:"",hallId:""})}><option value="">Select Location</option>{venues?.locations.map(l=><option key={l.id} value={l.id}>{l.name}</option>)}</select></Field>
     <Field label="Cinema"><select id="showtime-cinema" className={input} required value={form.cinemaId} onChange={e=>setForm({...form,cinemaId:e.target.value,hallId:""})}><option value="">Select Cinema</option>{venues?.cinemas.filter(c=>c.locationId===form.locationId).map(c=><option key={c.id} value={c.id}>{c.name}</option>)}</select></Field>
     <Field label="Hall"><select id="showtime-hall" className={input} required value={form.hallId} onChange={e=>setForm({...form,hallId:e.target.value})}><option value="">Select Hall</option>{venues?.halls.filter(h=>h.cinemaId===form.cinemaId).map(h=><option key={h.id} value={h.id}>{h.name}</option>)}</select></Field>
     <Field label="Start in Vietnam"><input id="showtime-start" className={input} type="datetime-local" step={1} required value={form.start} onChange={e=>setForm({...form,start:e.target.value})}/></Field>
     <Field label="Seat price (VND)"><input id="showtime-price" className={input} type="number" required min="0.01" max="999999999999.99" step="0.01" value={form.price} onChange={e=>setForm({...form,price:e.target.value})}/></Field>
     <Field label="Publication"><select id="showtime-status" className={input} value={form.status} onChange={e=>setForm({...form,status:e.target.value})}><option value="DRAFT">DRAFT</option><option value="PUBLISHED">PUBLISHED</option>{editing?.status==="REMOVED"&&<option value="REMOVED">REMOVED</option>}</select></Field>
    </fieldset>
    {editing&&<p className="mt-3 text-xs">Captured buffer: {editing.capturedBufferMinutes} minutes (settings version {editing.settingsVersion}); retained on edit.</p>}
    <div className="mt-4 flex gap-3"><button type="submit" className={adminPrimaryAction} disabled={saving||!venues}>{saving?"Saving...":editing?"Save Showtime":"Create Showtime"}</button>{editing&&<button type="button" className={button} disabled={saving} onClick={reset}>Cancel edit</button>}</div>
   </form>
  </section>
  {removing&&<section role="alertdialog" aria-label="Remove Showtime" className="rounded-xl border border-solid border-amber-300 bg-amber-50 p-5"><p>Remove {removing.movieTitle} at {vietnamTime(removing.startsAt)}? Its history and Hall layout lock remain.</p><button className={button} disabled={saving} onClick={()=>void mutate(()=>removeShowtime(removing))}>Confirm remove</button><button className={button} disabled={saving} onClick={()=>setRemoving(null)}>Cancel remove</button></section>}
  <section className="rounded-xl bg-white p-5"><h2 className="mb-4 text-lg">Hall schedule</h2>
   <div className="mb-4 flex flex-wrap gap-3"><Field label="Filter date in Vietnam"><input id="showtime-filter-date" className={input} type="date" value={on} onChange={e=>{setOn(e.target.value);setPage(0);}}/></Field><Field label="Filter Cinema"><select className={input} value={cinemaFilter} onChange={e=>{setCinemaFilter(e.target.value);setPage(0);}}><option value="">All Cinemas</option>{venues?.cinemas.map(c=><option key={c.id} value={c.id}>{c.name}</option>)}</select></Field></div>
   {!data?<p role="status">Loading Showtimes...</p>:<><div className="overflow-x-auto"><table id="showtimes-table" className="w-full border-collapse text-left text-xs"><thead><tr>{["Movie / Hall","Start / end (Vietnam)","Price","Captured buffer","Status","Actions"].map(h=><th className="border-b border-solid border-slate-200 p-3" key={h}>{h}</th>)}</tr></thead><tbody>{data.items.map(row=><tr key={row.id} data-showtime-id={row.id}><td className="p-3">{row.movieTitle}<small className="block">{row.locationName} / {row.cinemaName} / {row.hallName}</small></td><td className="whitespace-nowrap p-3">{vietnamTime(row.startsAt)}<small className="block">Ends {vietnamTime(row.endsAt)}</small></td><td className="p-3">{row.basePrice} VND</td><td className="p-3">{row.capturedBufferMinutes} min</td><td className="p-3">{row.status}</td><td className="space-x-2 whitespace-nowrap p-3"><button className={button} disabled={saving} onClick={()=>edit(row)}>Edit</button>{row.status!=="REMOVED"&&<button className={button} disabled={saving} onClick={()=>setRemoving(row)}>Remove</button>}</td></tr>)}</tbody></table></div>{!data.items.length&&<p>No Showtimes match these filters.</p>}<div className="mt-4 flex gap-4"><button className={button} disabled={!page} onClick={()=>setPage(page-1)}>Previous</button><span>{data.total} Showtimes / page {page+1}</span><button className={button} disabled={(page+1)*20>=data.total} onClick={()=>setPage(page+1)}>Next</button></div></>}
  </section>
 </div>;
}
