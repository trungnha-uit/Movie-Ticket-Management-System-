import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { startSocialAuth } from "../../api/identity-api";

const errors: Record<string, string> = {
  GOOGLE_ALREADY_LINKED: "This Google identity is already linked to an account.",
  GOOGLE_EMAIL_MISMATCH: "Choose a Google account with your current verified email.",
  GOOGLE_EMAIL_NOT_VERIFIED: "Google must verify this email before it can be linked.",
  ACCOUNT_UNAVAILABLE: "This account cannot use Google. Sign in again or contact an administrator.",
  LINK_REQUIRES_LOGIN: "Your session expired. Sign in again before linking Google.",
};

export default function GoogleLink() {
  const [params] = useSearchParams();
  const [error, setError] = useState("");
  const callbackError = params.get("googleLinkError");
  return <section aria-label="Google account" className="mt-6 grid gap-3 border-t border-[#e8e0d5] pt-5 text-[12px]">
    <h3 className="m-0 text-[14px]">Google sign-in</h3>
    {params.get("googleLink") === "success" && <p role="status">Google linked successfully. Your Customer account is unchanged.</p>}
    {(error || callbackError) && <p role="alert">{error || errors[callbackError!] || "Google linking was cancelled, expired or could not be completed. Try again."}</p>}
    <button type="button" className="rounded-md border border-[#a46a34] bg-transparent px-4 py-3 text-[#895529]" onClick={() => {
      try { startSocialAuth("google", "link", "/account"); }
      catch (failure) { setError(failure instanceof Error ? failure.message : "Google could not be opened."); }
    }}>Link Google</button>
    <p className="m-0 text-[#8e806f]">Use Google with your current verified email. Linking keeps your purchases on this account.</p>
  </section>;
}
