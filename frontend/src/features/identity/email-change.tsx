import { useRef, useState, type FormEvent } from "react";
import { confirmEmailChange, getProfile, requestEmailChange, resendEmailChange, type EmailChangeChallenge } from "../../api/identity-api";
import VerificationCodeInput from "./verification-code-input";

export default function EmailChange({ onChanged }: { onChanged: (email: string) => void }) {
  const [target, setTarget] = useState("");
  const [challenge, setChallenge] = useState<EmailChangeChallenge | null>(null);
  const [digits, setDigits] = useState<string[]>(Array(6).fill(""));
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  // Retain a key after a lost response; changing operation/input always gets a new key.
  const operation = useRef({ input: "", key: "" });
  const button = "rounded-md border border-[#a46a34] bg-transparent px-4 py-3 text-[#895529] disabled:opacity-50";
  async function run(kind: "request" | "confirm" | "resend") {
    if (pending) return;
    const input = JSON.stringify([kind, kind === "request" ? target.trim().toLowerCase() : challenge?.challengeId, kind === "confirm" ? digits.join("") : ""]);
    if (operation.current.input !== input) operation.current = { input, key: crypto.randomUUID() };
    setPending(true); setError(""); setNotice("");
    try {
      if (kind === "confirm" && challenge) {
        await confirmEmailChange(challenge.challengeId, digits.join(""), operation.current.key);
        const profile = await getProfile();
        if (!profile) throw new Error("Your session expired. Sign in to view your current email.");
        onChanged(profile.email); setChallenge(null); setTarget(""); setDigits(Array(6).fill(""));
        setNotice("Your verified email has been changed. Other sessions and old reset links have been revoked.");
        window.dispatchEvent(new Event("profile-updated"));
      } else {
        const next = kind === "request" ? await requestEmailChange(target.trim(), operation.current.key)
          : await resendEmailChange(challenge!.challengeId, operation.current.key);
        setChallenge(next); setDigits(Array(6).fill(""));
        setNotice(`A verification code was sent to ${next.targetEmail}. Your current email remains active until verification succeeds.`);
      }
    } catch (failure) { setError(failure instanceof Error ? failure.message : "Email change could not be completed."); }
    finally { setPending(false); }
  }
  function submit(event: FormEvent) { event.preventDefault(); void run(challenge ? "confirm" : "request"); }
  return <section aria-label="Change email" className="mt-6 grid gap-3 border-t border-[#e8e0d5] pt-5 text-[12px]">
    <h3 className="m-0 text-[14px]">Change email</h3>
    {error && <p role="alert">{error}</p>}
    {notice && <p role="status">{notice}</p>}
    <form onSubmit={submit} className="grid gap-3">
      {!challenge ? <label>New email
        <input id="new-email" type="email" required maxLength={254} value={target} disabled={pending}
          onChange={event => setTarget(event.target.value)} autoComplete="email"
          className="mt-2 w-full rounded-md border border-[#ded6ca] bg-white px-3 py-3" />
      </label> : <>
        <p>Verify {challenge.targetEmail}. The code expires in ten minutes. Five wrong attempts exhaust it.</p>
        <VerificationCodeInput digits={digits} onChange={setDigits} disabled={pending} />
      </>}
      <button className={button} type="submit" disabled={pending || (!!challenge && digits.join("").length !== 6)}>
        {pending ? "Please wait..." : challenge ? "Verify new email" : "Send email change code"}
      </button>
    </form>
    {challenge && <>
      <p>Resend is available sixty seconds after the last code. The server checks the deadline.</p>
      <button type="button" className={button} disabled={pending} onClick={() => void run("resend")}>Resend email change code</button>
      <button type="button" className={button} disabled={pending} onClick={() => { setChallenge(null); setError(""); setNotice(""); }}>Use a different email</button>
    </>}
  </section>;
}
