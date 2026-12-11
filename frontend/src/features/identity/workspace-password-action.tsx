import { useState } from "react";
import { KeyRound } from "lucide-react";
import { changeWorkspacePassword } from "../../api/identity-api";
import WorkspacePasswordDialog from "./workspace-password-dialog";

export default function WorkspacePasswordAction() {
	const [open, setOpen] = useState(false);
	return (
		<>
			<button type="button" onClick={() => setOpen(true)}
				className="flex min-h-11 w-full items-center gap-2 rounded-md border-0 bg-[#a6dec9] px-3 text-left text-xs font-semibold text-[#163b31] hover:bg-[#ccf1e3]">
				<KeyRound size={14} aria-hidden="true" />
				Change password
			</button>
			{open && <WorkspacePasswordDialog
				save={(newPassword, currentPassword) => changeWorkspacePassword(currentPassword, newPassword)}
				close={() => setOpen(false)}
			/>}
		</>
	);
}
