import type { AskResult } from "@/lib/types";

type Verification = NonNullable<AskResult["verification"]>;

/** Whether every number and town in the answer matched the facts behind it. */
export function VerificationBadge({ verification }: { verification: Verification | null }) {
  if (!verification) return null;
  return verification.passed ? (
    <p className="badge badge-ok">Every number matches its facts</p>
  ) : (
    <p className="badge badge-bad" role="alert">
      Verification failed: {verification.issues.length} problem(s)
    </p>
  );
}
