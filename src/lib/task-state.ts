import type { OperationTask } from './types';

export const taskActive = (task?: OperationTask) => !!task && ['running', 'cancelling', 'queued'].includes(task.status);

/** The worker assigns revisions. Arrival time is never evidence that a snapshot is newer. */
export function mergeTask(current: OperationTask | undefined, incoming: OperationTask): OperationTask {
  if (!current) return incoming;
  const before = current.revision ?? 0, after = incoming.revision ?? 0;
  if (after < before) return current;
  if (after === before && current.ended != null && incoming.ended == null) return current;
  return incoming;
}
export function taskEvent(current: OperationTask[], incoming: OperationTask) {
  return [mergeTask(current.find(t => t.id === incoming.id), incoming), ...current.filter(t => t.id !== incoming.id)].slice(0, 200);
}
export function taskSnapshot(current: OperationTask[], incoming: OperationTask[], atRequest: OperationTask[]) {
  const rows = incoming.map(t => mergeTask(current.find(c => c.id === t.id), t));
  // Preserve events received after this request started, including its terminal event.
  for (const task of current) if (!rows.some(t => t.id === task.id)) {
    const before = atRequest.find(t => t.id === task.id);
    if (!before || (task.revision ?? 0) > (before.revision ?? 0)) rows.push(task);
  }
  return rows.sort((a,b) => Number(taskActive(b))-Number(taskActive(a)) || b.started-a.started).slice(0,200);
}
