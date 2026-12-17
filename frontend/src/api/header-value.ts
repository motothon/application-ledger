/**
 * ブラウザの fetch は、ヘッダー値に ISO-8859-1 の外の文字があると送る前に例外にする。
 * API は X-Operator-Name を UTF-8 の文字列として保存する（curl が送るバイト列と同じ）。
 * UTF-8 の各バイトを Latin-1 の文字にすると、ブラウザはそのバイト列をそのまま送る。ASCII は変わらない。
 */
export function asHeaderByteString(value: string): string {
  const bytes = new TextEncoder().encode(value);
  let binary = "";
  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }
  return binary;
}
