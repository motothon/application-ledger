export function SessionHeader({ name }: { name: string }) {
  return (
    <header className="session-bar">
      <p>
        ログイン中: <strong data-testid="signed-in-name">{name}</strong>
      </p>
      <form action="/logout" method="post">
        <button type="submit">ログアウト</button>
      </form>
    </header>
  );
}
