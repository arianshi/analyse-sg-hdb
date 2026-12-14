type Props = {
  message: string;
  /** Asks for the data again. Without it the message is plain text. */
  onRetry?: () => void;
};

/** A failure the user can see and, when there is a way to retry, act on. */
export function ErrorBanner({ message, onRetry }: Props) {
  return (
    <div role="alert" className="error-banner">
      <p>{message}</p>
      {onRetry && (
        <button type="button" className="btn" onClick={onRetry}>
          Try again
        </button>
      )}
    </div>
  );
}
