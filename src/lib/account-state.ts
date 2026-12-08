import type { Account } from "./types";

export const minecraftProfileId=(account:Account)=>account.minecraft_profile_id??(account.java_owned===false?null:account.id);
export function microsoftConnected(account:Account|null|undefined,now=Date.now()/1000){return !!account&&!account.reauthentication_required&&account.expires_at>now;}

export function profileValid(account: Account | null | undefined): account is Account {
  return !!account && /^(?:[a-f\d]{32}|[a-f\d]{8}(?:-[a-f\d]{4}){3}-[a-f\d]{12})$/i.test(minecraftProfileId(account)??"")
    && account.java_owned!==false && !/^0+$/.test((minecraftProfileId(account)??"").replaceAll("-", "")) && /^[A-Za-z\d_]{1,16}$/.test(account.username);
}

export function accountReady(account: Account | null | undefined, now = Date.now() / 1000) {
  return profileValid(account) && !account.reauthentication_required && account.expires_at > now;
}

export function displayUuid(id: string) {
  const value = id.replaceAll("-", "");
  return /^[a-f\d]{32}$/i.test(value)
    ? `${value.slice(0, 8)}-${value.slice(8, 12)}-${value.slice(12, 16)}-${value.slice(16, 20)}-${value.slice(20)}` : id;
}

export function authProblem(message: string) {
  const text = message.toLowerCase();
  if (/approval|appid|application id/.test(text)) return { title: "Minecraft Services access pending", detail: "Microsoft sign-in succeeded. Minecraft Services rejected this application; SPUDZWARE’s application approval may still be pending. Please try again later." };
  if (/does not own|not owned/.test(text)) return { title: "Minecraft Java not owned", detail: "This Microsoft account has no verified Minecraft Java entitlement. You can retry with an account that owns Java Edition." };
  if (/ownership/.test(text)) return { title: "Ownership verification interrupted", detail: "Minecraft Services could not finish checking Java ownership. Try again in a moment." };
  if (/expired|reauthentication|invalid_grant/.test(text)) return { title: "Sign-in expired", detail: "Sign in again to create a fresh, secure session." };
  if (/declined|access_denied/.test(text)) return { title: "Microsoft sign-in declined", detail: "Sign-in was cancelled on Microsoft’s website. You can start again when you’re ready." };
  if (/network|connection interrupted|failed to connect|error sending request|timed out|offline|dns/.test(text)) return { title: "Connection interrupted", detail: "Check your internet connection, then try again. Your instances and worlds are safe." };
  if (/minecraft services|entitlement response|profile/.test(text)) return { title: "Minecraft Services unavailable", detail: "Minecraft Services could not complete ownership and profile verification. Try again in a moment." };
  if (/xbox|xsts|family/.test(text)) return { title: "Xbox account needs attention", detail: "Check your Xbox profile and family permissions, then sign in again." };
  return { title: "Minecraft connection interrupted", detail: "The account service could not complete verification. Try again in a moment." };
}
