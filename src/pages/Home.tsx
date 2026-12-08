import { Headset, Layers, Package, Server, Box, ArrowUpRight } from "lucide-react";
import { useApp } from "../lib/context";
import { Button, Note, PageHeader, SectionLink } from "../components/ui";
import { HomeCustomizeButton } from "../components/HomeAppearance";
import { ResumeWorld } from "../components/ResumeWorld";
import { InstanceCard } from "../components/InstanceCard";
import { desktopPreferences } from "../lib/desktop-library";
import { instanceArtwork } from "../components/ContentImage";
import { builtinImage } from "../lib/builtin-artwork";
import { imagePath } from "../lib/api";
import { MinecraftAccount } from "../components/MinecraftAccount";
import { InstanceConfiguration, InstanceSelector, RuntimeAction, useRuntimeState } from "../components/InstanceRuntime";
import art from "../assets/world.svg";

export function Home() {
  const app=useApp(),selected=app.selected;
  const runtime=useRuntimeState(selected);
  const account=app.data?.accounts.find(a=>a.id===app.settings.selected_account)??app.data?.accounts[0];
  const preferences=desktopPreferences(app.data).home;
  const background=preferences.background==="instance"&&selected?instanceArtwork(selected,app.data?.data_dir):preferences.background==="custom"&&app.data?.desktop?.background_path?imagePath(app.data.desktop.background_path):builtinImage(preferences.background)??art;
  const pinned=preferences.pinned.map(id=>app.data?.instances.find(i=>i.id===id)).filter((i):i is NonNullable<typeof i>=>!!i);
  const favorites=[...pinned,...(app.data?.instances??[]).filter(i=>i.favorite&&!preferences.pinned.includes(i.id))].slice(0,24);
  return <div className={`launcher-home home-personalized ${preferences.compact?"home-compact":""}`}>
    <div className="launcher-landscape" aria-hidden="true" style={{backgroundImage:`url("${background}")`}}/>
    <PageHeader kicker="YOUR WORLD. YOUR WAY." title="My Minecraft instance" description="Choose your world. Make it ready. Jump in."><HomeCustomizeButton/></PageHeader>
    {app.data?.desktop?.error&&<Note warning>{app.data.desktop.error}</Note>}
    <ResumeWorld/>
    <InstanceSelector state={runtime.state} checking={runtime.checking}/>
    {selected?<div className="runtime-home-grid" key={selected.id}><InstanceConfiguration instance={selected}/><RuntimeAction instance={selected} runtime={runtime}/></div>:<section className="instance-welcome"><Box size={34}/><h2>A home for every adventure.</h2><p>Create an instance from the selector above to choose a Minecraft version and loader. Installation starts after you review its components.</p></section>}
    {favorites.length>0&&<section className="home-favorites"><div className="section-heading"><div><span className="eyebrow">CLOSE AT HAND</span><h2>Pinned &amp; favourites</h2></div><Button variant="ghost" onClick={()=>app.navigate("library")}>All instances<ArrowUpRight size={15}/></Button></div><div className="home-pinned-list">{favorites.map(i=><InstanceCard key={i.id} instance={i}/>)}</div></section>}
    <div className="quick-access-heading"><span className="eyebrow">QUICK ACCESS</span><small>{selected?`For ${selected.name}`:"Your launcher"}</small></div>
    <div className="quick-links runtime-quick-links">
      <SectionLink title="Mods" description={selected?`${selected.mods.filter(m=>m.enabled&&m.kind==="mod").length} enabled · ${selected.loader}`:"Browse and manage mods"} icon={<Layers size={23}/>} onClick={()=>app.navigate("mods")}/>
      <SectionLink title="Modpacks" description="A complete way to play" icon={<Package size={23}/>} onClick={()=>app.navigate("modpacks")}/>
      <SectionLink title="Servers" description="Your people and worlds" icon={<Server size={23}/>} onClick={()=>app.navigate("servers")}/>
      <SectionLink title="Instances" description="Organize your collection" icon={<Box size={23}/>} onClick={()=>app.navigate("library")}/>
    </div>
    <div className="home-account-strip"><MinecraftAccount compact account={account} onConnect={app.signin}/></div>
    <div className="home-secondary-links"><button onClick={()=>app.navigate("hosting")}><Server size={17}/>Local Hosting<ArrowUpRight size={15}/></button><button onClick={()=>app.navigate("vr")}><Headset size={18}/>VR setup<ArrowUpRight size={15}/></button></div>
  </div>;
}
