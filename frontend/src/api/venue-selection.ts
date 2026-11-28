export const locationEvent="catalog-location-changed";
export function readLocation() {
 try { return localStorage.getItem("catalog-location") || ""; } catch { return ""; }
}
export function selectLocation(id:string) {
 try { if(id)localStorage.setItem("catalog-location",id);else localStorage.removeItem("catalog-location"); } catch { /* The selection still works for this visit. */ }
 window.dispatchEvent(new CustomEvent(locationEvent,{detail:id}));
}
