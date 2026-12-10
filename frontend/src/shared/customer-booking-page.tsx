import { useState, type ReactNode } from "react";
import SiteHeader from "../site-header";
import "./customer-booking-page.css";

export default function CustomerBookingPage({ step, className = "", showtimeHref, seatSelectionHref, children }: {
 step: 1 | 2 | 3 | 4; className?: string; showtimeHref?: string; seatSelectionHref?: string; children: ReactNode;
}) {
 const [scrolled, setScrolled] = useState(false);
 return <div className={`customer-booking-page ${className}`} onScroll={event => setScrolled(event.currentTarget.scrollTop > 20)}>
  <SiteHeader currentStep={step} scrolled={scrolled} showtimeHref={showtimeHref} seatSelectionHref={seatSelectionHref} />
  <main>{children}</main>
 </div>;
}
