import { createContext, useContext } from "react";
import type { Bootstrap, Instance, Job, Page, Settings, PackPreview } from "./types";
export interface AppContextValue {
  data: Bootstrap | null;
  page: Page;
  selected: Instance | null;
  settings: Settings;
  jobs: Job[];
  instanceSection?: string;
  navigate: (page: Page, id?: string, section?: string) => void;
  select: (id: string) => void;
  reload: () => Promise<void>;
  notify: (message: string, kind?: "success" | "error" | "info") => void;
  run: <T>(
    label: string,
    work: () => Promise<T>,
    success?: string,
  ) => Promise<T | null>;
  confirm: (
    title: string,
    message: string,
    destructive?: boolean,
  ) => Promise<boolean>;
  create: () => void;
  signin: () => void;
  play: (instance: Instance, vr?: boolean, server?: string, world?: string) => Promise<void>;
  upload?: (path?:string)=>Promise<void>;
  importPack: (path?: string, updateId?:string, preview?:PackPreview) => Promise<void>;
}
export const AppContext = createContext<AppContextValue | null>(null);
export const useApp = () => {
  const value = useContext(AppContext);
  if (!value) throw new Error("App context is missing");
  return value;
};
