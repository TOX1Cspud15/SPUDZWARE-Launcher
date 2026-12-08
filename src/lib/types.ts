export type Loader = "vanilla" | "fabric" | "quilt" | "forge" | "neoforge";
export interface InstalledMod {
  image_path?: string | null;
  provider_project_id?: string | null;
  provider_version_id?: string | null;
  project_id: string;
  version_id: string;
  name: string;
  version: string;
  filename: string;
  enabled: boolean;
  kind: string;
  hashes: Record<string, string>;
  url: string;
  published: string;
}
export interface Instance {
  profile_image?: string | null;
  pack_image?: string | null;
  profile_image_mode?: string;
  id: string;
  name: string;
  minecraft: string;
  loader: Loader;
  loader_version: string | null;
  status: string;
  java_major: number;
  ram_mb: number;
  custom_java: string | null;
  jvm_args: string[];
  favorite: boolean;
  vr: boolean;
  created_at: number;
  last_played: number | null;
  playtime_seconds: number;
  sessions: number;
  mods: InstalledMod[];
  background: string | null;
}
export interface Settings {
  schema: number;
  microsoft_client_id: string;
  microsoft_authority: "consumers" | "common";
  microsoft_development_override_enabled: boolean;
  selected_instance: string | null;
  selected_account: string | null;
  default_ram_mb: number;
  concurrent_downloads: number;
  backup_on_launch: boolean;
  backup_on_shutdown: boolean;
  backup_retention: number;
  notifications: boolean;
  discord_presence: boolean;
  minimize_on_launch: boolean;
  experimental_game_optimization: boolean;
  automatic_game_memory: boolean;
  developer_mode: boolean;
  update_channel: "stable" | "beta";
  window: Record<string, number> | null;
}
export interface Account {
  java_owned?: boolean;
  minecraft_profile_id?: string|null;
  microsoft_id?: string|null;
  avatar?: string|null;
  id: string;
  username: string;
  expires_at: number;
  last_used: number;
  reauthentication_required?: boolean;
  authentication_method?: "browser" | "device_code" | null;
}
export interface Server {
  id: string;
  name: string;
  address: string;
  instance_id: string;
  notes: string;
  favorite: boolean;
}
export interface JavaRuntime {
  path: string;
  major: number;
  vendor: string;
  managed: boolean;
}
export interface DownloadTask {
  id: string;
  label: string;
  status: string;
  received: number;
  total: number | null;
  speed: number;
  error: string | null;
  source:string;
  attempt:number;
  operation_id:string|null;
}
export interface OperationTask {revision?:number;control_requested?:string|null;installation?:{fingerprint:string;state:string;current:string|null;components:{id:string;name:string;status:string;reused:boolean}[];validation_done:number;validation_total:number};download_summary?:{received:number;known_total:number;files_complete:number;files_total:number;reused_files:number;reused_bytes:number;speed:number};id:string;action:string;label:string;instance_id:string|null;status:string;step:string;completed:number;total:number|null;unit:string;started:number;ended:number|null;cancellable:boolean;error:string|null;steps:string[]}
export interface DataIssue {kind:string;id:string;title:string;detail:string;path:string}
export interface VrRuntime {
  steamvr_running: boolean|null;
  meta_runtime_running: boolean|null;
  headset: string;
  controllers: string;
  detail: string;
}
export interface MicrosoftDiagnostics {
  restoreStages?: {current: string | null; results: Record<string, "PASS" | "FAIL" | "NOT RUN">};
  sessionStages?: {current: string | null; results: Record<string, "PASS" | "FAIL" | "NOT RUN">};
  configured: boolean;
  developmentBuild: boolean;
  source: "publisher" | "developmentOverride" | "storedAccount" | null;
  clientId: string | null;
  accountAudience: string | null;
  authority: "consumers" | "common" | null;
  windowsRedirect: string;
  browserPkce: string;
  deviceCode: string;
  publicClientFlow: string;
  androidRedirect: string | null;
  androidBrowser: string;
  questLogin: string;
  publisherClientId: string;
  secureTokenStorage: string;
  xboxAuthentication: string;
  minecraftServices: string;
  configurationError: string | null;
  notice: string;
  test?: {passed:boolean; deviceCode:string; secureTokenStorage:string; browserPkce:string; minecraftServices:string; testedAt:number};
}
export interface Bootstrap {
  desktop?: DesktopSnapshot;
  microsoft_auth?: MicrosoftDiagnostics;
  microsoft_publisher?: {clientId:string|null;authority:string|null;configured:boolean};
  hosting_active?:number;
  tasks:OperationTask[];
  issues:DataIssue[];
  safe_start:boolean;
  settings_damaged:boolean;
  instances: Instance[];
  accounts: Account[];
  settings: Settings;
  servers: Server[];
  java: JavaRuntime[];
  system: {
    os: string;
    os_version: string;
    arch: string;
    ram_mb: number;
    cpu: string;
    gpu: string;
  };
  downloads: DownloadTask[];
  running: string[];
  vr: VrRuntime;
  data_dir: string;
  version: string;
}
export interface Check {
  level: "ok" | "warning" | "error";
  title: string;
  detail: string;
}
export interface MinecraftVersion {
  id: string;
  type: string;
  releaseTime: string;
  url: string;
}
export const minecraftVersionChannels = [
  { id: "release", label: "Releases" },
  { id: "snapshot", label: "Snapshots" },
  { id: "old_beta", label: "Beta" },
  { id: "old_alpha", label: "Alpha" },
] as const;
export type MinecraftVersionChannel = (typeof minecraftVersionChannels)[number]["id"];

export interface Manifest {
  latest: { release: string; snapshot: string };
  versions: MinecraftVersion[];
}
export interface LoaderOption {
  loader: Loader;
  versions: { version: string; stable: boolean }[];
  supported: boolean;
  reason?: string;
}
export interface SearchHit {
  project_id: string;
  slug: string;
  title: string;
  description: string;
  author: string;
  downloads: number;
  follows: number;
  icon_url: string | null;
  categories: string[];
  versions: string[];
  project_type: string;
  date_modified: string;
  gallery: string[];
}
export interface SearchResults {
  hits: SearchHit[];
  offset: number;
  limit: number;
  total_hits: number;
}
export interface Project {
  id: string;
  slug: string;
  title: string;
  description: string;
  body: string;
  project_type: string;
  icon_url: string | null;
  downloads: number;
  followers: number;
  game_versions: string[];
  loaders: string[];
  updated: string;
  source_url: string | null;
  issues_url: string | null;
  gallery: { url: string; title: string | null; featured: boolean }[];
  license: { id: string; name: string };
}
export interface ModVersion {
  id: string;
  project_id: string;
  name: string;
  version_number: string;
  game_versions: string[];
  loaders: string[];
  files: {
    url: string;
    filename: string;
    primary: boolean;
    size: number;
    hashes: Record<string, string>;
  }[];
  dependencies: {
    project_id: string | null;
    version_id: string | null;
    dependency_type: string;
  }[];
  version_type: string;
  date_published: string;
}
export interface ModPlan {
  upload_sha256?: string;
  instance_id: string;
  root_project: string;
  root_version: string;
  items: {
    version: ModVersion;
    name: string;
    kind: string;
    dependency: boolean;
  }[];
  warnings: string[];
  bytes: number;
}
export interface FileItem {
  name: string;
  path: string;
  size: number;
  modified: number;
  thumbnail: string | null;
}
export interface Backup {
  name: string;
  label: string;
  kind: string;
  size: number;
  created_at: number;
}
export interface PackPreview {
 name:string;version:string;minecraft:string|null;loader:Loader|null;loader_version:string|null;files:number;mods?:number;bytes:number;notice:string;format?:string;sha256:string;warnings:string[];errors:string[];missing:string[];needs_minecraft_choice:boolean;needs_loader_choice:boolean;
}
export interface VrOption {
  minecraft: string;
  version_id: string;
  name: string;
  version: string;
  loader: string;
  published: string;
}
export interface Finding {
  evidence?: string;
  title: string;
  detail: string;
  confidence: string;
}
export interface Job {
  id: string;
  label: string;
  started: number;
}
export type Page =
  | "home"
  | "library"
  | "worlds"
  | "discover"
  | "mods"
  | "modpacks"
  | "vr"
  | "servers"
  | "hosting"
  | "account"
  | "skins"
  | "downloads"
  | "screenshots"
  | "settings"
  | "instance";
export interface InstanceLabels { group: string; tags: string[] }
export interface HomePreferences { background: string; compact: boolean; pinned: string[]; custom_background: string | null }
export interface DesktopPreferences { schema: number; home: HomePreferences; instances: Record<string, InstanceLabels> }
export interface DesktopSnapshot { preferences: DesktopPreferences; background_path: string | null; error: string | null }
export interface SavedWorld {
  instance_id: string; instance_name: string; minecraft: string; loader: Loader;
  folder: string; name: string; last_played: number | null; modified: number;
  version: string | null; data_version: number | null; mode: string;
  thumbnail: string | null; quick_play: boolean; warning: string | null;
}
export interface WorldSize { instance_id: string; folder: string; size: number | null; error: string | null }
export const defaultSettings: Settings = {
  schema: 1,
  microsoft_client_id: "",
  microsoft_authority: "consumers",
  microsoft_development_override_enabled: false,
  selected_instance: null,
  selected_account: null,
  default_ram_mb: 4096,
  concurrent_downloads: 6,
  backup_on_launch: true,
  backup_on_shutdown: false,
  backup_retention: 10,
  notifications: true,
  discord_presence: true,
  minimize_on_launch: false,
  experimental_game_optimization: false,
  automatic_game_memory: false,
  developer_mode: false,
  update_channel: "stable",
  window: null,
};
