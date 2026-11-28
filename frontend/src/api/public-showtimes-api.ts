export type Availability = {total:number;available:number;held:number;booked:number;status:"AVAILABLE"|"SOLD_OUT"|"TEMPORARILY_UNAVAILABLE"};
export type PublicScreening = {id:string;movieId:string;movieTitle:string;locationId:string;locationName:string;cinemaId:string;cinemaName:string;hallId:string;hallName:string;startsAt:string;endsAt:string;basePrice:string;currency:string;availability:Availability};
export type ScreeningPage = {items:PublicScreening[];total:number;page:number;size:number;serverTime:string};
export class ScreeningNotFound extends Error {}
async function read(path:string,signal:AbortSignal){
 const response=await fetch(path,{signal,cache:"no-store"});
 if(response.status===404)throw new ScreeningNotFound();
 if(!response.ok||!response.headers.get("content-type")?.includes("json"))throw new Error("Showtimes could not be loaded. Please try again.");
 return response.json();
}
export function getPublicShowtimes(movieId:string,filters:{locationId:string;cinemaId:string;on:string;page:number},signal:AbortSignal):Promise<ScreeningPage>{
 const params=new URLSearchParams({movieId,size:"20",page:String(filters.page),on:filters.on});
 if(filters.locationId)params.set("locationId",filters.locationId);
 if(filters.cinemaId)params.set("cinemaId",filters.cinemaId);
 return read(`/api/v1/showtimes?${params}`,signal);
}
export const getPublicScreening=(id:string,signal:AbortSignal):Promise<{screening:PublicScreening;serverTime:string}>=>read(`/api/v1/showtimes/${encodeURIComponent(id)}`,signal);
export const screeningPath=(id:string)=>`/seat-selection?showtime=${encodeURIComponent(id)}`;
export const vietnamDate=(instant=new Date())=>new Intl.DateTimeFormat("sv-SE",{timeZone:"Asia/Ho_Chi_Minh",year:"numeric",month:"2-digit",day:"2-digit"}).format(instant);
export const screeningTime=(instant:string)=>new Intl.DateTimeFormat("en-GB",{timeZone:"Asia/Ho_Chi_Minh",dateStyle:"medium",timeStyle:"short"}).format(new Date(instant));
export const availabilityLabel=(value:Availability)=>value.status==="SOLD_OUT"?"Sold Out":value.status==="TEMPORARILY_UNAVAILABLE"?"Temporarily unavailable":`${value.available} seats available`;
