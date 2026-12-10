import { useState } from "react";
import { KeyRound } from "lucide-react";
import { changeWorkspacePassword } from "../../api/identity-api";
import WorkspacePasswordDialog from "./workspace-password-dialog";

export default function WorkspacePasswordAction() {
	const [open, setOpen] = useState(false);
	return (
		<>
			<button type="button" onClick={() => setOpen(true)}
				className="flex min-h-11 items-center gap-1.5 rounded-md border-0 bg-transparent px-2 text-left text-[11px] text-[#aeb8c7] hover:bg-[#1a2431] hover:text-white">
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
