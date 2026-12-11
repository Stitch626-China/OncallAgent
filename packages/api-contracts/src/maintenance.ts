/** 手动清理当前用户终态任务事件，默认 dry-run。 */
export interface CleanupJobEventsRequest {
  readonly olderThanDays: number;
  readonly confirm?: boolean;
}

export interface CleanupJobEventsResponse {
  readonly cutoff: string;
  readonly matchedJobs: number;
  readonly matchedEvents: number;
  readonly estimatedBytes: number;
  readonly deleted: boolean;
}
