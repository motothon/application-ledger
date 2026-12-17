export async function runOrLog<T>(label: string, run: () => Promise<T>): Promise<T | null> {
  try {
    return await run();
  } catch {
    console.error(label);
    return null;
  }
}
