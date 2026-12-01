import { adminResponse, mutateAdmin } from "./admin-api";

export type VenueLocation = {id:string;name:string;code:string};
export type VenueCinema = {id:string;locationId:string;name:string;address:string;opensBeforeMinutes:number;closesAfterMinutes:number};
export type VenueHall = {id:string;cinemaId:string;layoutId:string;name:string;layoutLockedAt:string|null;seatCount:number};
export type VenueLayout = {id:string;name:string;positions:{seatCode:string;rowLabel:string;columnNumber:number;x:number;y:number}[]};
export type VenueSnapshot = {locations:VenueLocation[];cinemas:VenueCinema[];halls:VenueHall[];layouts:VenueLayout[]};
export async function getVenues(signal:AbortSignal):Promise<VenueSnapshot> {
 return adminResponse(await fetch("/api/v1/admin/venues",{credentials:"include",cache:"no-store",signal}));
}
export const saveVenue = (resource:string,id:string|undefined,input:unknown) => mutateAdmin(`/api/v1/admin/${resource}${id?`/${id}`:""}`,id?"PUT":"POST",input);
export const createVenueLayout = (name: string, seats: string[]): Promise<VenueLayout> =>
 mutateAdmin("/api/v1/admin/layouts", "POST", { name, seats });
export async function getLocations(signal:AbortSignal):Promise<VenueLocation[]> {
 const response=await fetch("/api/v1/locations",{signal,cache:"no-store"});
 if(!response.ok) throw new Error("Locations could not be loaded.");
 return response.json();
}
