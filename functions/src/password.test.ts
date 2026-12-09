import test from "node:test";
import assert from "node:assert/strict";
import { hashEmployeePassword, verifyEmployeePassword } from "./password";

test("employee password hash verifies the correct password", () => {
  const encoded = hashEmployeePassword("A-strong-password-2026");
  assert.equal(verifyEmployeePassword("A-strong-password-2026", encoded), true);
  assert.equal(verifyEmployeePassword("wrong-password", encoded), false);
});

test("malformed and unsupported password hashes are rejected", () => {
  assert.equal(verifyEmployeePassword("anything", "plain-text-password"), false);
  assert.equal(verifyEmployeePassword("anything", "pbkdf2:1:AA==:AA=="), false);
});
