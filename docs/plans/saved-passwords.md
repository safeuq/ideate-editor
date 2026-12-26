# Saved passwords (issue 906)

State of 2026-12-26 12:18 IST: built for macOS, Android, Windows and Linux.
The backend keeps no passwords itself: it asks the client that is connected. Before
Ideate answered, Git | Update Project over HTTPS waited two minutes.

## What the backend sends and expects

1. **Request.** An application topic, `com.intellij.credentialStore.CredentialsRequest`, on the
   subscription Ideate already has (`RemoteTopicApi.subscribe`):

   | Field | Example (made up) |
   |---|---|
   | `backendId` | `"xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"`, made once by the backend and kept in its settings |
   | `type` | `"GET"` or `"SET"` |
   | `attributes` | `{"serviceName": "IntelliJ Platform Git HTTP — http://someone@localhost:8080", "userName": "http://someone@localhost:8080", "isPasswordMemoryOnly": false, "cacheDeniedItems": true}` |
   | `credentials` | absent or null for GET and for removing; for saving `{"userName": "…", "password": ["a", "B", "="]}`: the encrypted text as an array of single characters |
   | `requestId` | an id for the answer |

2. **Key.** `com.intellij.credentialStore.CredentialStoreCallbackApi.getEncryptionKey(publicKey)`:
   the client sends the public half of a new RSA key (2048 bits, X.509) and gets the backend's AES
   key (256 bits), encrypted with `RSA/ECB/OAEPWithSHA-256AndMGF1Padding`. The backend makes its
   key once per run. MGF1 uses SHA-1. Only the password is encrypted, with `AES/ECB/PKCS5Padding` and then Base64;
   service and account names are not.
3. **Answer.** `callback(requestId, {"value": credentials or null, "status": …}, error)`.

   | Status | What the backend makes of it |
   |---|---|
   | `OK` with a value | that login |
   | `OK` without a value | no saved login |
   | `ACCESS_DENIED` | empty credentials, so no password |
   | `ERROR` | no saved login |

   A text in `error` is written to the backend's log as an error. The same answer also goes to
   other open requests for the same entry.
4. **Kind of store.** `setRemoteProviderType("KEYCHAIN")` or `("MEMORY_ONLY")` when the client
   connects. The backend uses it to say whether a password is only kept in memory.

**Waiting.** Two minutes, or ten seconds when the backend's own UI waits (a progress "Retrieving
Credentials" is shown). After that it goes on without a password. An answer that comes later is
ignored.

**Git.** Without a password (`OK` without a value, `ACCESS_DENIED`, `ERROR`) Git asks its next
source and in the end shows its login dialog. A login the server refuses is removed again with a SET
without credentials (`GitHttpGuiAuthenticator`). Git asks only when it remembers a user name for the
address or the address has one.

## What JetBrains Client does

- It only touches entries whose service name starts with `IntelliJ Platform`; every other request
  gets `ACCESS_DENIED`.
- It has the question "Password Storage Access" (Always Allow for This Backend, Allow for This
  Session, Deny), but the registry key `ide.remote.credential.store.access.dialog` is **off** by
  default: then it reads and saves without asking.
- With the question on: "always" is kept by `backendId` in the application's settings, without an
  end; "this session" and Deny last until the client ends, and Deny isn't asked again. Requests that
  come while the question is open wait for the one answer.
- The entries are IntelliJ's own (`KeyChainCredentialStore`): on macOS generic passwords of the
  login Keychain, service = `serviceName`, account = `userName`. A login saved in IntelliJ is found.

## What Ideate does

1. **Answering** (`SavedPasswords`, one per connection): one request after the other, so that a login
   saved and then removed ends as removed. Every request gets an answer, also after a failure, and
   `error` stays empty. An entry whose service name doesn't start with `IntelliJ Platform` is refused
   with `ACCESS_DENIED` before anything else, for reading, saving and removing.
2. **Question** (`PasswordAccessDialog`, Deviation D106): asked before the first access, always.

   | Answer | How long it lasts |
   |---|---|
   | Always Allow for This Backend | as long as the backend has the same id **and** either the same certificate or the same origin (below), also after Ideate restarts |
   | Allow for This Session | until the connection ends |
   | Deny (the default button) | until the connection ends; every request gets `ACCESS_DENIED` at once |

   "Always" is kept in `password-access.json` in Ideate's data, only the newest for each id, e.g.
   `{"4c1f…": {"certificate": "F66A…", "origin": "ssh:SHA256:nThbg6…:someone"}}`. An open question
   goes when the connection ends.

   The id alone proves nothing, because any backend can send it. The certificate is checked by the
   connection, but a backend makes a new one at every start. The **origin** outlasts a restart (issue
   907). It says who named the certificate, when Ideate asked for the join link itself:

   | The backend was opened from | Origin | After a restart of the backend |
   |---|---|---|
   | an SSH host | `ssh:` + SHA-256 of the host key accepted for this connection + the name used for the login | not asked |
   | This device (desktop) | `this-computer`: Ideate ran the status command itself, as its own user | not asked |
   | a pasted link, also one with `127.0.0.1` or through a forwarded port; Termux on Android | none | asked once more |

   Another host key (also one the user accepted), another account of the same host and a pasted link
   with the same id are asked. The text of a link can't hold an origin. An "always" without an origin
   gets one only by a yes on a connection that has one.

   What this doesn't stop: a program that runs on the host, or for This device on this computer, as the
   same user or as root, can read the id and answer Ideate's status command, so it can stand for the
   backend. The user accepted this for This device on 2026-12-26.
   `password-access.json` isn't signed either: on the desktop only its owner can write it, so a program
   running as the same user can put its own id and certificate there, and Ideate takes them at its
   next start.
3. **macOS** (`KeychainPasswordStore`): the login Keychain, under IntelliJ's names and by its rules for
   finding, saving and removing (`KeyChainCredentialStore`). Only the entry the backend names is
   looked up; the Keychain is never listed.
4. **Windows and Linux** (`MemoryPasswordStore`, Deviation D107): memory only, until
   the connection ends. The backend is told `MEMORY_ONLY`.
5. **Android** (`EncryptedPasswordStore`): the app's own preferences file `saved-passwords`, each login
   encrypted with AES-GCM under a key of its own in the Android Keystore. The names in the file are
   hashes, because a service's name holds the account. The file isn't backed up or moved to another
   device; a login that can't be decrypted counts as not saved. The backend is told `KEYCHAIN`, its
   name for a store that lasts.
   Checked on an Android 14 tablet (2026-12-26): a Git login saved there was used after a restart of
   both the backend and Ideate, without being asked for.

**Never in a log:** the topic's content, service and account names, the backend's id, keys, and the
text of a failure. The log has the kind of a request, the user's answer and the type of a failure.
`FleetRpc` names the method and the type of the error for a message it can't read, not the message.

## Checked

With a backend and a small Git server of the test's own and a made-up login (macOS):

- Deny: the backend's login dialog comes at once, and nothing is saved.
- "Always" with no saved login: the login dialog comes, and the login is saved in the Keychain.
- After a restart of the backend: asked again; "Allow for This Session" uses the saved login, without
  a login dialog, and the update goes through.

`KeychainPasswordStoreTest` saves, reads, changes and removes one made-up entry in the real Keychain. It
runs only with `IDEATE_KEYCHAIN_TEST=1`.

## Not checked

Whether macOS asks for permission when Ideate reads an entry that IntelliJ saved. The entries in the
checks above were made by Ideate itself, and macOS didn't ask for those.
