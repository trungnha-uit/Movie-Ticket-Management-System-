import { useEffect, useState } from "react";
import { catalogMovie, getCatalog, getGenres, type CatalogMovie } from "../../api/catalog-api";
import { locationEvent,readLocation } from "../../api/venue-selection";

export function useCatalog(page=0, search="", genre="", size=20) {
 const [state,setState] = useState<{movies:CatalogMovie[];total:number;genres:string[];loading:boolean;error:string}>({movies:[],total:0,genres:[],loading:true,error:""});
 const [revision,setRevision] = useState(0);
 const [location,setLocation]=useState(readLocation);
 useEffect(()=>{
  const changed=(event:Event)=>setLocation((event as CustomEvent<string>).detail);
  window.addEventListener(locationEvent,changed);
  return ()=>window.removeEventListener(locationEvent,changed);
 },[]);
 useEffect(() => {
  const controller = new AbortController();
  Promise.all([getCatalog(page,search,genre,controller.signal,size,location),getGenres(controller.signal)])
   .then(([result, genres]) => { if (!controller.signal.aborted) setState({movies:result.items.map(catalogMovie),total:result.total,genres:genres.map(g=>g.name),loading:false,error:""}); })
   .catch(error => { if (!controller.signal.aborted) setState({movies:[],total:0,genres:[],loading:false,error:error instanceof Error?error.message:"Catalog unavailable."}); });
  return () => controller.abort();
 },[page,search,genre,size,revision,location]);
 return {...state,retry:()=>setRevision(value=>value+1)};
}
