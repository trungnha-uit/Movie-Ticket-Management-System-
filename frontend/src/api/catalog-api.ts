import type { AdminMovie, AdminPage } from "./admin-api";

export type CatalogMovie = {
 id: string; slug: string; title: string; genre: string[]; label: string;
 minutes: number; rating: string; image: string; description: string;
};
export function catalogMovie(movie: AdminMovie): CatalogMovie {
 return { id: movie.id, slug: movie.slug, title: movie.title, genre: movie.genres,
  label: movie.genres.join(" / "), minutes: movie.durationMinutes, rating: movie.ageRating,
  image: movie.posterUrl, description: movie.description };
}
async function read(path: string, signal: AbortSignal) {
 const response = await fetch(path, { signal, cache: "no-store", credentials: "include" });
 if (response.status === 404) throw new CatalogNotFound();
 if (!response.ok || !response.headers.get("content-type")?.includes("json")) throw new Error("Movies could not be loaded. Please try again.");
 return response.json();
}
export class CatalogNotFound extends Error {}
export async function getCatalog(page: number, search: string, genre: string, signal: AbortSignal, size=20,location=""): Promise<AdminPage<AdminMovie>> {
 const params=new URLSearchParams({ page: String(page), size: String(size), search, genre: genre === "All Genres" ? "" : genre });
 if(location)params.set("locationId",location);
 const result = await read(`/api/v1/movies?${params}`,signal);
 if (!Array.isArray(result.items) || !Number.isSafeInteger(result.total)) throw new Error("Unexpected catalog response.");
 return result;
}
export const getMovie = (id: string, signal: AbortSignal): Promise<AdminMovie> => read(`/api/v1/movies/${encodeURIComponent(id)}`, signal);
export const getGenres = (signal: AbortSignal): Promise<{name:string;slug:string}[]> => read("/api/v1/genres",signal);
export const movieListPath = (genre="All Genres") => genre === "All Genres" ? "/movie-list" : `/movie-list?genre=${encodeURIComponent(genre)}`;
export const movieShowtimePath = (movie: {slug:string}) => `/movie-showtime?movie=${encodeURIComponent(movie.slug)}`;
