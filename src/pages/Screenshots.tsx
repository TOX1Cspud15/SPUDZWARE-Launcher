import { Camera } from "lucide-react";
import { useApp } from "../lib/context";
import { Button, Empty, PageHeader } from "../components/ui";
import { FileManager } from "../components/FileManager";
export function Screenshots() {
  const app = useApp();
  return (
    <>
      <PageHeader
        kicker="MADE IN MINECRAFT"
        title="Keep the moments that matter."
        description="Your builds, your adventures, your slightly questionable creeper encounters."
      >
        {!!app.data?.instances.length && (
          <select
            aria-label="Screenshot instance"
            value={app.selected?.id ?? ""}
            onChange={(e) => app.select(e.target.value)}
          >
            {app.data.instances.map((i) => (
              <option key={i.id} value={i.id}>
                {i.name}
              </option>
            ))}
          </select>
        )}
      </PageHeader>
      {app.selected ? (
        <FileManager instance={app.selected} kind="screenshots" />
      ) : (
        <Empty
          icon={<Camera size={33} />}
          title="A gallery of your own"
          detail="Create an instance and take a screenshot in Minecraft with F2. Your captured moments will appear here."
          action={<Button onClick={app.create}>Create instance</Button>}
        />
      )}
    </>
  );
}
