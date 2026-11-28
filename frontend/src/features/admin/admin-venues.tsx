import { useEffect, useState, type ReactNode } from "react";
import { AdminAccessError, mutateAdmin } from "../../api/admin-api";
import { getVenues, saveVenue, type VenueSnapshot } from "../../api/venue-api";
import { useAdminDataStore } from "./admin-data";

const field="mt-1 box-border w-full rounded-lg border border-solid border-[#dce3e9] bg-white p-3 text-sm";
const button="rounded-lg border border-solid border-[#dce3e9] bg-white px-4 py-2 text-sm disabled:opacity-40";
const primary=button+" bg-[#148477] text-white";
function Field({label,children}:{label:string;children:ReactNode}) { return <label className="block text-xs font-semibold">{label}{children}</label>; }

export default function AdminVenues() {
 const store=useAdminDataStore();
 const [data,setData]=useState<VenueSnapshot>();
 const [revision,setRevision]=useState(0);
 const [error,setError]=useState("");
 const [notice,setNotice]=useState("");
 const [saving,setSaving]=useState(false);
 const [location,setLocation]=useState({id:"",name:"",code:""});
 const [cinema,setCinema]=useState({id:"",locationId:"",name:"",address:"",opens:"",closes:""});
 const [hall,setHall]=useState({id:"",cinemaId:"",layoutId:"",name:""});
 const [assignment,setAssignment]=useState({hallId:"",layoutId:""});
 useEffect(()=>{
  const controller=new AbortController();
  getVenues(controller.signal).then(result=>{if(!controller.signal.aborted)setData(result);})
   .catch(failure=>{if(!controller.signal.aborted){if(failure instanceof AdminAccessError)store.deny(failure);else setError("Venues could not be loaded. Try again.");}});
  return ()=>controller.abort();
 },[revision,store]);
 async function save(action:()=>Promise<unknown>,clear:()=>void) {
  if(saving)return;setSaving(true);setError("");setNotice("");
  try {await action();clear();setNotice("Venue saved.");setRevision(value=>value+1);}
  catch(failure){if(failure instanceof AdminAccessError)store.deny(failure);else setError(failure instanceof Error?failure.message:"Venue could not be saved.");}
  finally{setSaving(false);}
 }
 if(!data)return <div role={error?"alert":"status"}>{error||"Loading venues..."}{error&&<button onClick={()=>setRevision(value=>value+1)}>Try again</button>}</div>;
 const selectedHall=data.halls.find(value=>value.id===assignment.hallId);
 return <div className="space-y-6"><h1 className="text-2xl font-semibold">Venue management</h1>
  <p className="text-sm text-[#697387]">Configure project Locations, Cinemas and Halls using predefined seat layouts.</p>
  {error&&<p role="alert" className="text-red-700">{error}</p>}{notice&&<p role="status" className="text-emerald-700">{notice}</p>}
  <fieldset disabled={saving} className="m-0 grid min-w-0 gap-6 border-0 p-0 xl:grid-cols-2">
   <section className="space-y-4 rounded-xl bg-white p-5"><h2>Locations</h2>
    <ul>{data.locations.map(value=><li key={value.id} className="mb-2 flex items-center justify-between gap-2"><span>{value.name} ({value.code})</span><button className={button} onClick={()=>setLocation(value)}>Edit</button></li>)}</ul>
    <form id="location-form" className="space-y-3" onSubmit={event=>{event.preventDefault();void save(()=>saveVenue("locations",location.id||undefined,{name:location.name,code:location.code}),()=>setLocation({id:"",name:"",code:""}));}}>
     <Field label="Location name"><input id="venue-location-name" className={field} required maxLength={200} value={location.name} onChange={e=>setLocation({...location,name:e.target.value})}/></Field>
     <Field label="Location code"><input id="venue-location-code" className={field} required maxLength={80} value={location.code} onChange={e=>setLocation({...location,code:e.target.value})}/></Field>
     <button className={primary}>{location.id?"Save Location":"Add Location"}</button>{location.id&&<button className={button} type="button" onClick={()=>setLocation({id:"",name:"",code:""})}>Cancel</button>}
    </form>
   </section>
   <section className="space-y-4 rounded-xl bg-white p-5"><h2>Cinemas</h2>
    <ul>{data.cinemas.map(value=><li key={value.id} className="mb-2 flex items-center justify-between gap-2"><span>{value.name} / {data.locations.find(l=>l.id===value.locationId)?.name}<small className="block">Check-in: {value.opensBeforeMinutes} min before / {value.closesAfterMinutes} min after</small></span><button className={button} onClick={()=>setCinema({id:value.id,locationId:value.locationId,name:value.name,address:value.address,opens:String(value.opensBeforeMinutes),closes:String(value.closesAfterMinutes)})}>Edit</button></li>)}</ul>
    <form id="cinema-form" className="space-y-3" onSubmit={event=>{event.preventDefault();void save(()=>saveVenue("cinemas",cinema.id||undefined,{locationId:cinema.locationId,name:cinema.name,address:cinema.address,opensBeforeMinutes:Number(cinema.opens),closesAfterMinutes:Number(cinema.closes)}),()=>setCinema({id:"",locationId:"",name:"",address:"",opens:"",closes:""}));}}>
     <Field label="Cinema Location"><select id="venue-cinema-location" className={field} required disabled={Boolean(cinema.id)} value={cinema.locationId} onChange={e=>setCinema({...cinema,locationId:e.target.value})}><option value="">Select Location</option>{data.locations.map(value=><option key={value.id} value={value.id}>{value.name}</option>)}</select></Field>
     <Field label="Cinema name"><input id="venue-cinema-name" className={field} required maxLength={200} value={cinema.name} onChange={e=>setCinema({...cinema,name:e.target.value})}/></Field>
     <Field label="Cinema address"><input id="venue-cinema-address" className={field} required maxLength={1000} value={cinema.address} onChange={e=>setCinema({...cinema,address:e.target.value})}/></Field>
     <div className="grid gap-3 sm:grid-cols-2"><Field label="Opens minutes before Showtime"><input id="venue-opens" className={field} type="number" required min={0} max={2147483647} step={1} value={cinema.opens} onChange={e=>setCinema({...cinema,opens:e.target.value})}/></Field>
     <Field label="Closes minutes after Showtime"><input id="venue-closes" className={field} type="number" required min={0} max={2147483647} step={1} value={cinema.closes} onChange={e=>setCinema({...cinema,closes:e.target.value})}/></Field></div>
     <button className={primary}>{cinema.id?"Save Cinema":"Add Cinema"}</button>{cinema.id&&<button className={button} type="button" onClick={()=>setCinema({id:"",locationId:"",name:"",address:"",opens:"",closes:""})}>Cancel</button>}
    </form>
   </section>
   <section className="space-y-4 rounded-xl bg-white p-5"><h2>Halls</h2>{!data.layouts.some(l=>l.positions.length)&&<p role="status">No predefined layouts configured. Load approved templates before creating Halls.</p>}
    <ul>{data.halls.map(value=><li key={value.id} className="mb-3">{value.name} / {data.cinemas.find(c=>c.id===value.cinemaId)?.name} / {value.seatCount} seats <button className={button} onClick={()=>setHall({id:value.id,cinemaId:value.cinemaId,layoutId:value.layoutId,name:value.name})}>Edit name</button> <small>{value.layoutLockedAt?"Layout permanently locked":"Layout can be assigned before first Showtime"}</small></li>)}</ul>
    <form id="hall-form" className="space-y-3" onSubmit={event=>{event.preventDefault();void save(()=>saveVenue("halls",hall.id||undefined,hall),()=>setHall({id:"",cinemaId:"",layoutId:"",name:""}));}}>
     <Field label="Hall Cinema"><select id="venue-hall-cinema" className={field} required disabled={Boolean(hall.id)} value={hall.cinemaId} onChange={e=>setHall({...hall,cinemaId:e.target.value})}><option value="">Select Cinema</option>{data.cinemas.map(value=><option key={value.id} value={value.id}>{value.name} / {data.locations.find(l=>l.id===value.locationId)?.name}</option>)}</select></Field>
     <Field label="Hall name"><input id="venue-hall-name" className={field} required maxLength={200} value={hall.name} onChange={e=>setHall({...hall,name:e.target.value})}/></Field>
     <Field label="Predefined layout"><select id="venue-hall-layout" className={field} required disabled={Boolean(hall.id)} value={hall.layoutId} onChange={e=>setHall({...hall,layoutId:e.target.value})}><option value="">Select layout</option>{data.layouts.filter(l=>l.positions.length).map(value=><option key={value.id} value={value.id}>{value.name} ({value.positions.length} seats)</option>)}</select></Field>
     <button className={primary}>{hall.id?"Save Hall":"Add Hall"}</button>{hall.id&&<button className={button} type="button" onClick={()=>setHall({id:"",cinemaId:"",layoutId:"",name:""})}>Cancel</button>}
    </form>
   </section>
   <section className="space-y-4 rounded-xl bg-white p-5"><h2>Assign predefined layout</h2><p className="text-xs">After any Showtime use, including draft or removed, this Hall keeps its layout permanently.</p>
    <form id="layout-form" className="space-y-3" onSubmit={event=>{event.preventDefault();if(selectedHall)void save(()=>mutateAdmin(`/api/v1/admin/halls/${selectedHall.id}/layout`,"PUT",{cinemaId:selectedHall.cinemaId,layoutId:assignment.layoutId}),()=>setAssignment({hallId:"",layoutId:""}));}}>
     <Field label="Existing Hall"><select id="venue-existing-hall" className={field} required value={assignment.hallId} onChange={e=>setAssignment({hallId:e.target.value,layoutId:""})}><option value="">Select Hall</option>{data.halls.map(value=><option key={value.id} value={value.id}>{value.name} / {data.cinemas.find(c=>c.id===value.cinemaId)?.name}</option>)}</select></Field>
     <Field label="Replacement layout"><select id="venue-replacement-layout" className={field} required disabled={Boolean(selectedHall?.layoutLockedAt)} value={assignment.layoutId} onChange={e=>setAssignment({...assignment,layoutId:e.target.value})}><option value="">Select predefined layout</option>{data.layouts.filter(l=>l.positions.length).map(value=><option key={value.id} value={value.id}>{value.name} ({value.positions.length} seats)</option>)}</select></Field>
     {selectedHall?.layoutLockedAt&&<p role="status">This Hall layout is permanently locked.</p>}
     <button className={primary} disabled={!selectedHall||Boolean(selectedHall.layoutLockedAt)}>Assign layout</button>
    </form>
    {assignment.layoutId&&<div aria-label="Layout preview" className="flex flex-wrap gap-2">{data.layouts.find(l=>l.id===assignment.layoutId)?.positions.map(p=><span className="rounded bg-slate-100 p-2 text-xs" key={p.seatCode}>{p.seatCode}</span>)}</div>}
   </section>
  </fieldset>
 </div>;
}
