import { pbkdf2Sync, randomBytes, timingSafeEqual } from "node:crypto";

const ITERATIONS = 120_000;
const KEY_LENGTH = 32;
const DIGEST = "sha256";

export function hashEmployeePassword(password: string): string {
  const salt = randomBytes(16);
  const derived = pbkdf2Sync(password, salt, ITERATIONS, KEY_LENGTH, DIGEST);
  return `pbkdf2:${ITERATIONS}:${salt.toString("base64")}:${derived.toString("base64")}`;
}

export function verifyEmployeePassword(password: string, encoded: string): boolean {
  const parts = encoded.split(":");
  if (parts.length !== 4 || parts[0] !== "pbkdf2") return false;
  const iterations = Number(parts[1]);
  if (!Number.isInteger(iterations) || iterations < 100_000 || iterations > 500_000) return false;

  try {
    const salt = Buffer.from(parts[2], "base64");
    const expected = Buffer.from(parts[3], "base64");
    if (salt.length !== 16 || expected.length !== KEY_LENGTH) return false;
    const actual = pbkdf2Sync(password, salt, iterations, KEY_LENGTH, DIGEST);
    return timingSafeEqual(expected, actual);
  } catch {
    return false;
  }
}
