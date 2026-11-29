import { redirect } from "next/navigation";
import { getSetupState, getSession } from "@/lib/identity-server";
import { sessionHome } from "@/lib/roles";
import { getPublicWebsite } from "@/lib/website-server";
import { WebsiteView } from "@/components/website-view";

export const dynamic = "force-dynamic";
export default async function WebsitePage() {
  const [setup, site, session] = await Promise.all([getSetupState(), getPublicWebsite(), getSession()]);
  if (setup?.requierePropietario) redirect("/instalacion");
  const unavailable = !setup ? "setup" : !site ? "publication" : undefined;
  const panel = session.state === "authenticated" ? sessionHome(session.profile) : undefined;
  return <WebsiteView content={site?.contenido ?? null} precios={site?.precios} unavailable={unavailable} panel={panel}/>;
}
