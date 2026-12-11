import { useRef, useState, type ReactNode } from "react";
import { Link } from "react-router-dom";
import { ArrowLeft, Clapperboard, LogOut, Menu, ShieldCheck, X, type LucideIcon } from "lucide-react";

type WorkspaceSection = {
	id: string;
	label: string;
	to: string;
	icon: LucideIcon;
};

type WorkspaceLayoutProps = {
	workspace: "Admin" | "Staff";
	home: string;
	fullName: string;
	roleLabel: string;
	sections: readonly WorkspaceSection[];
	active: string;
	onSectionIntent?: (id: string) => void;
	onSignOut: () => void;
	signingOut: boolean;
	signOutError: string;
	accountActions: ReactNode;
	headerActions?: ReactNode;
	className: string;
	children: ReactNode;
};

export default function WorkspaceLayout({
	workspace, home, fullName, roleLabel, sections, active, onSectionIntent,
	onSignOut, signingOut, signOutError, accountActions, headerActions, className, children,
}: WorkspaceLayoutProps) {
	const [mobileMenu, setMobileMenu] = useState(false);
	const menuButton = useRef<HTMLButtonElement>(null);
	const closeButton = useRef<HTMLButtonElement>(null);
	const menuName = workspace.toLowerCase() + " navigation";
	const navigationId = workspace.toLowerCase() + "-navigation";
	const activeLabel = sections.find(section => section.id === active)?.label;
	const initials = fullName.trim().split(/\s+/).slice(0, 2).map(part => part[0]).join("");
	const printHidden = workspace === "Staff" ? "print:hidden" : "";

	function closeMenu() {
		setMobileMenu(false);
		if (mobileMenu) menuButton.current?.focus();
	}

	return (
		<div
			className={`flex h-dvh overflow-hidden font-[Arial,Helvetica,sans-serif] ${className}`}
			onKeyDown={event => {
				if (mobileMenu && event.key === "Escape") closeMenu();
			}}
		>
			{mobileMenu && (
				<button
					type="button"
					aria-label="Close navigation"
					tabIndex={-1}
					className={`fixed inset-0 z-30 border-0 bg-black/40 md:hidden ${printHidden}`}
					onClick={closeMenu}
				/>
			)}
			<aside
				id={navigationId}
				aria-label={`${workspace} navigation`}
				className={`${mobileMenu ? "flex" : "hidden"} fixed inset-y-0 left-0 z-40 w-[216px] shrink-0 flex-col bg-[#111821] text-[#8a94a5] md:static md:flex ${printHidden}`}
			>
				<div className="flex h-20 shrink-0 items-center justify-between px-4 md:px-6">
					<Link
						to={home}
						onClick={closeMenu}
						className="flex min-h-11 items-center gap-2.5 tracking-[-.035em] text-[#f6f8fb] no-underline"
					>
						<span className="grid size-7 shrink-0 place-items-center rounded-lg bg-[#8cd1bb] text-[#153d35]">
							<Clapperboard size={17} aria-hidden="true" />
						</span>
						<span className="flex flex-col leading-tight">
							<strong className="whitespace-nowrap text-[15px]">THE LUMIÈRE</strong>
							<small className="mt-1 text-[8px] tracking-[.12em]">CINÉMATHÈQUE</small>
						</span>
						<span className="sr-only">{workspace} dashboard</span>
					</Link>
					<button
						ref={closeButton}
						type="button"
						aria-label={`Close ${menuName}`}
						className="grid size-11 shrink-0 cursor-pointer place-items-center rounded-md border-0 bg-transparent text-[#aeb8c7] hover:text-white md:hidden"
						onClick={closeMenu}
					>
						<X size={18} aria-hidden="true" />
					</button>
				</div>
				<div className="flex min-h-0 flex-1 flex-col overflow-y-auto overscroll-contain [color-scheme:dark] [&>*]:shrink-0">
					<p className="m-0 px-6 pb-2 pt-3 text-[9px] tracking-[.12em] text-[#8a94a5]">WORKSPACE</p>
					<nav aria-label="Workspace sections" className="space-y-1 px-3">
						{sections.map(item => (
							<Link
								key={item.id}
								to={item.to}
								aria-current={active === item.id ? "page" : undefined}
								onClick={closeMenu}
								onPointerEnter={() => onSectionIntent?.(item.id)}
								onFocus={() => onSectionIntent?.(item.id)}
								className={`box-border flex min-h-11 items-center gap-3 rounded-md px-3 py-3 text-xs no-underline transition-colors motion-reduce:transition-none ${active === item.id ? "bg-[#1d3c37] text-[#dff5ed]" : "text-[#8a94a5] hover:bg-[#1a2431] hover:text-white"}`}
							>
								<item.icon className="shrink-0" size={17} aria-hidden="true" />
								{item.label}
							</Link>
						))}
					</nav>
					<p className="m-0 px-6 pb-3 pt-9 text-[9px] tracking-[.12em]">PLATFORM</p>
					<Link to="/" onClick={closeMenu}
						className="mx-3 flex min-h-11 items-center gap-3 rounded-md px-3 text-xs text-[#aeb8c7] no-underline hover:bg-[#1a2431] hover:text-white">
						<ArrowLeft size={17} aria-hidden="true" /> Back to cinema
					</Link>
					<div className="mt-auto p-3">
						<div className="rounded-lg border border-solid border-[#263241] bg-[#1b2430] p-3">
							<div className="flex items-center gap-2 text-[10px] text-[#dce7e4]">
								<ShieldCheck size={14} className="text-[#8cd1bb]" aria-hidden="true" />
								{workspace} access
							</div>
							<p className="m-0 pt-2 text-[10px] leading-4 text-[#aeb8c7]">Your workspace is protected by your account permissions.</p>
						</div>
					</div>
				</div>
				<div className="shrink-0 border-0 border-t border-solid border-[#25303e] pb-[env(safe-area-inset-bottom)]">
					<div className="px-3 pt-3">{accountActions}</div>
					<div className="flex items-center gap-2.5 px-4 py-2">
						<span aria-hidden="true" className="grid size-8 shrink-0 place-items-center rounded-full bg-[#d9cbb7] text-[11px] text-[#413a31]">
							{initials}
						</span>
						<div className="min-w-0 flex-1">
							<p className="m-0 truncate text-[11px] text-[#e3e7ed]" title={fullName}>{fullName}</p>
							<p className="m-0 pt-1 text-[10px]">{roleLabel}</p>
						</div>
						<button
							type="button"
							aria-label="Sign out"
							disabled={signingOut}
							onClick={onSignOut}
							className="grid size-11 shrink-0 cursor-pointer place-items-center rounded-lg border-0 bg-[#8e2933] text-white hover:bg-[#b33240] disabled:cursor-wait disabled:opacity-40"
						>
							<LogOut size={15} aria-hidden="true" />
							<span className="sr-only">Sign out</span>
						</button>
					</div>
					{signOutError && (
						<p role="alert" className="m-0 px-4 pb-4 text-[11px] text-[#f2b6aa]">{signOutError}</p>
					)}
				</div>
			</aside>
			<div className={`flex min-w-0 flex-1 flex-col ${workspace === "Staff" ? "print:block" : ""}`}>
				<header className={`flex min-h-16 shrink-0 items-center justify-between gap-4 border-0 border-b border-solid border-[#e6e9ef] bg-white px-5 md:px-7 ${printHidden}`}>
					<div className="flex min-w-0 items-center gap-3">
						<button
							ref={menuButton}
							type="button"
							aria-label={`Open ${menuName}`}
							aria-controls={navigationId}
							aria-expanded={mobileMenu}
							className="grid size-11 shrink-0 cursor-pointer place-items-center rounded-md border-0 bg-transparent text-[#697387] hover:bg-[#f5f6fa] md:hidden"
							onClick={() => {
								setMobileMenu(true);
								requestAnimationFrame(() => closeButton.current?.focus());
							}}
						>
							<Menu size={20} aria-hidden="true" />
						</button>
						<span className="text-[11px] text-[#697387]">
							<span className="hidden sm:inline">Workspace <span className="mx-2 text-[#8a94a5]">/</span></span>
							<span className="text-[#354056]">{activeLabel}</span>
						</span>
					</div>
					<div className="flex min-w-0 items-center gap-5">
						{headerActions}
						<span className="hidden items-center gap-1.5 whitespace-nowrap text-[10px] text-[#697387] lg:flex">
							<span aria-hidden="true" className="size-1.5 rounded-full bg-[#148477]" />
							{workspace} workspace
						</span>
					</div>
				</header>
				{children}
			</div>
		</div>
	);
}
