import type { CSSProperties } from "react";
import "./cinema-seat-map.css";

type Seat = { id: string; row: string; column: number; code: string; state: string };

export default function CinemaSeatMap({ seats, selected, limit, locked, onSelect }: {
 seats: Seat[]; selected: string[]; limit: number; locked: boolean; onSelect: (id: string) => void;
}) {
 const columnCount = Math.max(0, ...seats.map(seat => seat.column));
 const rows = [...new Set(seats.map(seat => seat.row))].sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));
 return <div className="cinema-seat-map">
  <div className="cinema-seat-scroll" aria-label="Seat map" tabIndex={0}>
   <div className="cinema-seat-hall" style={{ "--seat-columns": columnCount } as CSSProperties}>
    <div className="cinema-seat-screen">Screen</div>
    {rows.map(row => <div className="cinema-seat-row" key={row} role="group" aria-label={`Row ${row}`}>
     {seats.filter(seat => seat.row === row).sort((a, b) => a.column - b.column).map(seat => {
      const chosen = selected.includes(seat.id) || seat.state === "SELECTED";
      const state = chosen ? "selected" : seat.state.toLowerCase();
      return <button type="button" className={`seat-selection-seat ${state}`} key={seat.id}
       style={{ gridColumn: seat.column }} data-seat-id={seat.id} title={state}
       aria-label={`${seat.code} ${state}`} aria-pressed={chosen}
       disabled={locked || seat.state !== "AVAILABLE" || (!chosen && selected.length >= limit)}
       onClick={() => onSelect(seat.id)}>{seat.code}</button>;
     })}
    </div>)}
   </div>
  </div>
  <ul className="cinema-seat-legend" aria-label="Seat status legend">
   {["Available", "Selected", "Held", "Booked"].map(state => <li key={state}><span className={state.toLowerCase()} aria-hidden="true" />{state}</li>)}
  </ul>
 </div>;
}
