import {adminResponse,mutateAdmin,type AdminPage} from "./admin-api";

export type Showtime={id:string;movieId:string;movieTitle:string;locationId:string;locationName:string;cinemaId:string;cinemaName:string;hallId:string;hallName:string;
 startsAt:string;endsAt:string;bufferEndsAt:string;basePrice:string;currency:string;status:"DRAFT"|"PUBLISHED"|"REMOVED";settingsVersion:number;capturedBufferMinutes:number;version:number};
export type ShowtimeInput={movieId:string;locationId:string;cinemaId:string;hallId:string;startsAt:string;basePrice:string;status:string;expectedVersion?:number};
export async function getAdminShowtimes(filters:{locationId?:string;cinemaId?:string;on?:string;page:number},signal:AbortSignal):Promise<AdminPage<Showtime>>{
 const params=new URLSearchParams({page:String(filters.page),size:"20"});
 for(const key of ["locationId","cinemaId","on"] as const)if(filters[key])params.set(key,filters[key]);
 const result=await adminResponse(await fetch(`/api/v1/admin/showtimes?${params}`,{credentials:"include",cache:"no-store",signal}));
 if(!Array.isArray(result.items)||!Number.isSafeInteger(result.total)||!result.items.every((s:Showtime)=>Number.isSafeInteger(s.version)&&s.version>0))throw new Error("Unexpected Showtime response.");
 return result;
}
export const saveShowtime=(id:string|undefined,input:ShowtimeInput):Promise<Showtime>=>mutateAdmin(`/api/v1/admin/showtimes${id?`/${id}`:""}`,id?"PUT":"POST",input);
export const removeShowtime=(row:Showtime):Promise<Showtime>=>mutateAdmin(`/api/v1/admin/showtimes/${row.id}/remove`,"POST",{expectedVersion:row.version});
export function vietnamInput(instant:string){
 const parts=new Intl.DateTimeFormat("sv-SE",{timeZone:"Asia/Ho_Chi_Minh",year:"numeric",month:"2-digit",day:"2-digit",hour:"2-digit",minute:"2-digit",second:"2-digit",hourCycle:"h23"}).formatToParts(new Date(instant));
 const get=(type:string)=>parts.find(part=>part.type===type)?.value||"";
 return `${get("year")}-${get("month")}-${get("day")}T${get("hour")}:${get("minute")}:${get("second")}`;
}
export const vietnamTime=(instant:string)=>new Intl.DateTimeFormat("en-GB",{timeZone:"Asia/Ho_Chi_Minh",dateStyle:"medium",timeStyle:"short"}).format(new Date(instant));
