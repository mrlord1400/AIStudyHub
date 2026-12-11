#!/usr/bin/env bash
# Security regression checks against a RUNNING AIStudyHub (T7.3): the Verify steps of Phases 1-3 as curl calls.
#
#   BASE=http://localhost:8080/AIStudyHub ADMIN_EMAIL=... ADMIN_PASSWORD=... \
#       bash docs/remediation/verify/security-regression.sh
#
# It registers four throw-away students, creates folders, documents, chat sessions and friendships through the app,
# and deletes those accounts again at the end. Everything is checked through the app (no SQL), so it works on any
# instance. Use a development or throw-away database all the same: it writes data and fills the audit log.
# Restart the app (or wait a minute) before running it twice: the last check uses up login attempts for this address.
# Exit code: 0 all passed, 1 at least one FAIL, 2 could not set up.
set -uo pipefail

BASE="${BASE:-http://localhost:8080/AIStudyHub}"
BASE="${BASE%/}"
: "${ADMIN_EMAIL:?set ADMIN_EMAIL to an existing admin account}"
: "${ADMIN_PASSWORD:?set ADMIN_PASSWORD}"
if ! [[ "$BASE" =~ ^https?://(localhost|127\.0\.0\.1)(:[0-9]+)?(/|$) ]]; then
  echo "refusing to run against a non-local BASE: $BASE"
  exit 2
fi

# Git Bash must not rewrite arguments that look like paths. All files are relative to the work directory.
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
cd "$WORK" || exit 2

PASSED=0
FAILED=0
SKIPPED=0
pass() { PASSED=$((PASSED + 1)); echo "PASS  $1"; }
fail() { FAILED=$((FAILED + 1)); echo "FAIL  $1   [status=$STATUS location=$LOC]"; }
skip() { SKIPPED=$((SKIPPED + 1)); echo "SKIP  $1"; }
abort() { echo "SETUP FAILED: $1   [status=$STATUS location=$LOC]"; exit 2; }
check() { # check <description> <command...>
  local what="$1"
  shift
  if "$@"; then pass "$what"; else fail "$what"; fi
}

# ---------------------------------------------------------------- HTTP
STATUS=""
LOC=""
declare -A TOKEN

request() { # request <jar> <path> [curl args...]  -> STATUS, LOC, files "body" and "headers". Redirects are not followed.
  local jar="$1" path="$2"
  shift 2
  : > body
  : > headers
  STATUS="$(curl -s --max-time 60 -c "$jar" -b "$jar" -D headers -o body -w '%{http_code}' "$@" "$BASE$path")"
  LOC="$(tr -d '\r' < headers | sed -n 's/^[Ll]ocation: //p' | head -1)"
}
get() { request "$@"; }
post() { # post <jar> <path> [name=value ...]  with the jar's CSRF token
  local jar="$1" path="$2" args=() p
  shift 2
  for p in "$@"; do args+=(--data-urlencode "$p"); done
  [ ${#args[@]} -gt 0 ] || args=(--data "")
  request "$jar" "$path" -H "X-CSRF-Token: ${TOKEN[$jar]:-}" "${args[@]}"
}
upload() { # upload <jar> <file> [name=value ...]
  local jar="$1" file="$2" args=() p
  shift 2
  for p in "$@"; do args+=(--form-string "$p"); done
  request "$jar" /UploadController -H "X-CSRF-Token: ${TOKEN[$jar]:-}" --form-string action=upload \
    ${args[@]+"${args[@]}"} -F "file=@$file"
}
refresh_token() { # refresh_token <jar> <page that includes csrf_head.jspf>
  get "$1" "$2"
  TOKEN[$1]="$(sed -n 's/.*<meta name="csrf-token" content="\([^"]*\)".*/\1/p' body | head -1)"
  [ -n "${TOKEN[$1]}" ] || abort "no CSRF token on $2 for $1"
}
login() { # login <jar> <email> <password> [extra fields...]
  local jar="$1" email="$2" password="$3"
  shift 3
  rm -f "$jar"
  refresh_token "$jar" /login.jsp
  post "$jar" /AuthController action=login "email=$email" "password=$password" "$@"
}

is() { [ "$STATUS" = "$1" ]; }
redirects() { [[ "$STATUS" == 30? && "$LOC" == *"$1"* ]]; }
has() { grep -qF -- "$1" body; }
lacks() { ! grep -qF -- "$1" body; }
signed_in() { redirects /user_dashboard.jsp || redirects /admin_dashboard.jsp; }
deleted_without_error() { redirects "AdminController?action=listUsers" && [[ "$LOC" != *error=* ]]; }
login_refused() { login probe "$1" "$2"; redirects error=invalid_credentials; }
cookie() { awk -v n="$1" '$6 == n { v = $7 } END { print v }' "$2"; }
row_id() { sed -n "s/.*\"id\":\"\([0-9]*\)\",\"name\":\"$1\".*/\1/p" body | head -1; }
user_id_of() { # user_id_of <jar> <email>
  get "$1" "/FriendController?action=findUserByEmail&email=$2"
  sed -n 's/.*name="addresseeId" value="\([0-9]*\)".*/\1/p' body | head -1
}
new_document() { # new_document <jar> <file> <title> <permission>  -> DOC
  upload "$1" "$2"
  DOC="$(sed -n 's/.*docId=\([0-9]*\).*/\1/p' <<< "$LOC")"
  [ -n "$DOC" ] || abort "upload of $2 as $1 did not reach the confirm step"
  post "$1" /UploadController action=confirm "title=$3" "sharingPermission=$4"
  redirects uploadSuccess=1 || abort "confirm of $3 failed"
}

# ---------------------------------------------------------------- fixtures
SFX="$(date +%s)"
PW='T7-Regress!pass1'
EA="t7a$SFX@example.test"
EB="t7b$SFX@example.test"
EC="t7c$SFX@example.test"
ED="t7d$SFX@example.test"

printf 'private notes of B %s\n' "$SFX" > private.txt
printf 'friends notes of B %s\n' "$SFX" > friends.txt
printf 'public notes of B %s\n' "$SFX" > public.txt
printf 'own notes of A %s\n' "$SFX" > own.txt
printf '%%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%%%EOF\n' > real.pdf
printf '<html><script>alert(1)</script></html>\n' > fake.pdf
printf '<%% out.print("x"); %%>\n' > shell.jsp
printf '<html></html>\n' > page.html
printf 'MZ-not-really' > tool.exe

echo "== setup on $BASE"
rm -f anon
refresh_token anon /login.jsp
for pair in "a:$EA" "b:$EB" "c:$EC" "d:$ED"; do
  post anon /AuthController action=register "email=${pair#*:}" "username=t7${pair%%:*}$SFX" "password=$PW"
  login "${pair%%:*}" "${pair#*:}" "$PW"
  signed_in || abort "cannot register and sign in ${pair#*:}"
  [ "${pair%%:*}" = d ] || refresh_token "${pair%%:*}" /document_upload.jsp
done
login admin "$ADMIN_EMAIL" "$ADMIN_PASSWORD"
redirects /admin_dashboard.jsp || abort "ADMIN_EMAIL / ADMIN_PASSWORD did not sign in as an admin"
refresh_token admin /document_upload.jsp

IDA="$(user_id_of b "$EA")"
IDB="$(user_id_of a "$EB")"
IDC="$(user_id_of a "$EC")"
IDD="$(user_id_of a "$ED")"
IDADMIN="$(user_id_of a "$ADMIN_EMAIL")"
[ -n "$IDA" ] && [ -n "$IDB" ] && [ -n "$IDC" ] && [ -n "$IDD" ] || abort "cannot read the new user ids"

FOLDER_B="t7folderB$SFX"
post b /FolderController action=createFolder "folderName=$FOLDER_B"
get b "/FolderController?action=viewFolder"
FB="$(row_id "$FOLDER_B")"
[ -n "$FB" ] || abort "cannot create B's folder"

new_document b private.txt "t7private$SFX" PRIVATE
DOC_PRIVATE="$DOC"
new_document b friends.txt "t7friends$SFX" FRIENDS_ONLY
DOC_FRIENDS="$DOC"
new_document a own.txt "t7own$SFX" PRIVATE
DOC_A="$DOC"

# ---------------------------------------------------------------- T1.1
echo "== T1.1 one auth gate"
post anon /AdminController action=createUser "username=t7evil$SFX" "email=evil$SFX@example.test" "password=$PW" role=ADMIN
check "anonymous createUser is sent to login" redirects /login.jsp
check "anonymous createUser created no account" login_refused "evil$SFX@example.test" "$PW"
for path in "/AdminController?action=listUsers" /admin/system-config /admin_manageUser.jsp "/MainController?action=listUsers"; do
  get a "$path"
  check "student gets 403 on $path" is 403
  get admin "$path"
  check "admin gets 200 on $path" is 200
done
post a /ReportConfigController action=reportConfigDelete reasonCode=SPAM
check "student cannot delete a report reason" is 403
for path in /login.jsp /register.jsp /forgot_password.jsp /guest_dashboard.jsp; do
  get anon "$path"
  check "guest can open $path" is 200
done
get anon /user_dashboard.jsp
check "guest cannot open the dashboard" redirects /login.jsp

# ---------------------------------------------------------------- T1.2
echo "== T1.2 document edit/delete only by the owner"
get a "/DocumentController?action=editDoc&docId=$DOC_PRIVATE"
check "A cannot open B's edit page" redirects error=not_found
post a /DocumentController action=updateDoc "docId=$DOC_PRIVATE" "title=t7hacked$SFX" sharingPermission=PUBLIC
check "A cannot update B's document" redirects error=not_found
post a /DocumentController action=updatePermission "docId=$DOC_PRIVATE" sharingPermission=PUBLIC
check "A cannot change the sharing of B's document" redirects error=not_found
post a /DocumentController action=deleteDoc "docId=$DOC_PRIVATE"
check "A cannot delete B's document" redirects error=not_found
get b "/DocumentController?action=viewPage&docId=$DOC_PRIVATE"
check "B's document keeps its title" has "t7private$SFX"
get b "/DocumentController?action=downloadDoc&docId=$DOC_PRIVATE"
check "B's file is still there" has "private notes of B $SFX"
get anon "/DocumentController?action=viewDoc&docId=$DOC_PRIVATE"
check "B's document was not made public" is 404

# ---------------------------------------------------------------- T1.3 / T1.5
echo "== T1.3 friends-only documents, T1.5 friendship state machine"
post a /FriendController action=createFriendship "addresseeId=$IDB"
post a /FriendController action=updateFriendshipStatus "targetUserId=$IDB" status=ACCEPTED
check "the requester cannot accept their own request" redirects error=update_failed
get a "/DocumentController?action=downloadDoc&docId=$DOC_FRIENDS"
check "a pending request gives no access" is 404
post b /FriendController action=updateFriendshipStatus "targetUserId=$IDA" status=ACCEPTED
check "the addressee can accept" redirects success=status_updated
get a "/DocumentController?action=viewDoc&docId=$DOC_FRIENDS"
check "a friend can view a friends-only document" is 200
get a "/DocumentController?action=downloadDoc&docId=$DOC_FRIENDS"
check "a friend can download it" has "friends notes of B $SFX"
get c "/DocumentController?action=viewDoc&docId=$DOC_FRIENDS"
check "a stranger cannot view it" is 404
get c "/DocumentController?action=downloadDoc&docId=$DOC_FRIENDS"
check "a stranger cannot download it" is 404
post c /DocumentController action=toggleBookmark "docId=$DOC_FRIENDS"
check "a stranger cannot bookmark it" is 404
post c /FriendController action=createFriendship "addresseeId=$IDB"
post b /FriendController action=updateFriendshipStatus "targetUserId=$IDC" status=BLOCKED
check "B can block C" redirects success=status_updated
post c /FriendController action=updateFriendshipStatus "targetUserId=$IDB" status=ACCEPTED
check "a blocked user cannot accept" redirects error=update_failed
post c /FriendController action=deleteFriendship "targetUserId=$IDB" returnPath=friendList
check "a blocked user cannot remove the block" redirects error=
post c /FriendController action=createFriendship "addresseeId=$IDB"
check "a blocked user cannot send a new request" redirects error=already_exists

# ---------------------------------------------------------------- T1.4
echo "== T1.4 chat sessions belong to their owner"
SESSION_B="t7chatB$SFX"
post b /SessionController action=createSession "sessionName=$SESSION_B"
SB="$(sed -n 's/.*sessionId=\([0-9]*\).*/\1/p' <<< "$LOC")"
[ -n "$SB" ] || abort "cannot create B's chat session"
post a /ChatBotController message=hello "sessionId=$SB"
check "A cannot write into B's chat" is 404
post a /SessionController action=updateSessionName "sessionId=$SB" sessionNewName=hacked
check "A cannot rename B's chat" is 404
post a /SessionController action=pinSession "sessionId=$SB" isPinned=true
check "A cannot pin B's chat" is 404
post a /SessionController action=deleteMessagesFrom "sessionId=$SB" messageId=1
check "A cannot delete messages in B's chat" is 404
post a /SessionController action=deleteSession "sessionId=$SB"
check "A cannot delete B's chat" is 404
get a "/SessionController?action=viewSession&sessionId=$SB"
check "A cannot open B's chat" redirects error=unauthorized
get a "/SessionController?action=findSessionByName&sessionName=$SESSION_B"
check "A's search does not return B's chat" lacks "$SESSION_B"
get b "/SessionController?action=findSessionByName&sessionName=$SESSION_B"
check "B's chat still exists under its name" has "$SESSION_B"

# ---------------------------------------------------------------- T1.6
echo "== T1.6 folder ids must belong to the caller"
post a /FolderController action=createFolder "folderName=t7sub$SFX" "currentFolderId=$FB"
check "A cannot create a folder inside B's folder" redirects error=invalid_folder
upload a own.txt "folderId=$FB"
check "A cannot upload into B's folder" has "Thư mục không hợp lệ."
post a /DocumentController action=updateDoc "docId=$DOC_A" "title=t7own$SFX" "folderId=$FB"
check "A cannot move a document into B's folder" has "Thư mục không hợp lệ."
get b "/FolderController?action=viewFolder&folderId=$FB"
check "B's folder holds nothing of A's" lacks "t7own$SFX"

# ---------------------------------------------------------------- T1.7
echo "== T1.7 admin input validation"
post admin /AdminController action=createUser "username=t7bad$SFX" "email=bad$SFX@example.test" "password=$PW" role=SUPERUSER
check "an unknown role is refused" redirects error=invalid_input
check "and no account was created" login_refused "bad$SFX@example.test" "$PW"
post admin /AdminController action=updateUser "user_id=$IDA" "newUsername=t7a$SFX" "newEmail=$EA" newRole=STUDENT newStatus=GOD newBalance=0 newTierId=2
check "an unknown status is refused" redirects error=invalid_input
post admin /AdminController action=updateUser "user_id=$IDA" "newUsername=t7a$SFX" "newEmail=$EA" newRole=STUDENT newStatus=ACTIVE newBalance=-5 newTierId=2
check "a negative balance is refused" redirects error=invalid_input
if [ -n "$IDADMIN" ]; then
  post admin /AdminController action=deleteUser "user_id=$IDADMIN"
  check "an admin cannot delete their own account" redirects error=self_modify
else
  skip "admin self-delete (admin id not found through the friend search)"
fi

# ---------------------------------------------------------------- T2.1 / T2.3
echo "== T2.1 / T2.3 uploads"
for jar in anon a admin; do
  get "$jar" /uploads/anything.pdf
  check "/uploads/ answers 404 for $jar" is 404
done
for file in shell.jsp page.html tool.exe fake.pdf; do
  upload a "$file"
  check "$file is rejected" is 200
done
upload a real.pdf
check "a real PDF is accepted" redirects step=edit
post a /UploadController action=cancel

# ---------------------------------------------------------------- T3.1
echo "== T3.1 hostile names are shown as text"
RAW='<img src=x onerror=alert(1)>'
HOSTILE="t7x$SFX\"><img src=x onerror=alert(1)>"
post a /FolderController action=createFolder "folderName=$HOSTILE"
get a "/FolderController?action=viewFolder"
check "folder name: present on the dashboard" has "t7x$SFX"
check "folder name: not live markup" lacks "$RAW"
post a /SessionController action=createSession "sessionName=$HOSTILE"
get a "/SessionController?action=chatMain"
check "chat name: present in the list" has "t7x$SFX"
check "chat name: not live markup" lacks "$RAW"
new_document b public.txt "$HOSTILE" PUBLIC
DOC_HOSTILE="$DOC"
get anon "/DocumentController?action=viewPublicPage&docId=$DOC_HOSTILE"
check "document title: present on the public page" has "t7x$SFX"
check "document title: not live markup for a guest" lacks "$RAW"
get admin "/AdminController?action=listPublicDocs"
check "document title: not live markup for the admin" lacks "$RAW"

# ---------------------------------------------------------------- T3.2
echo "== T3.2 CSRF"
request a /FolderController --data-urlencode action=createFolder --data-urlencode "folderName=t7nocsrf$SFX"
check "POST without a token is refused" is 403
request a /FolderController -H "X-CSRF-Token: wrong" --data-urlencode action=createFolder --data-urlencode "folderName=t7nocsrf$SFX"
check "POST with a wrong token is refused" is 403
request a /FolderController -H "X-CSRF-Token: ${TOKEN[b]}" --data-urlencode action=createFolder --data-urlencode "folderName=t7nocsrf$SFX"
check "POST with another session's token is refused" is 403
get a "/FolderController?action=viewFolder"
check "none of them created a folder" lacks "t7nocsrf$SFX"
for q in "/DocumentController?action=deleteDoc&docId=$DOC_A" "/FolderController?action=deleteFolder&folderId=$FB" \
  "/AuthController?action=logout" "/FriendController?action=deleteFriendship&targetUserId=$IDB"; do
  get a "$q"
  check "GET ${q%%&*} answers 405" is 405
done

# ---------------------------------------------------------------- T3.3
echo "== T3.3 session and headers"
rm -f s
refresh_token s /login.jsp
BEFORE="$(cookie JSESSIONID s)"
for header in "X-Content-Type-Options: nosniff" "X-Frame-Options: SAMEORIGIN" "Referrer-Policy: same-origin"; do
  check "header $header" grep -qi "^$header" headers
done
check "session cookie is HttpOnly" grep -qi '^Set-Cookie: JSESSIONID=.*HttpOnly' headers
check "session cookie is SameSite=Lax" grep -qi '^Set-Cookie: JSESSIONID=.*SameSite=Lax' headers
post s /AuthController action=login "email=$ED" "password=$PW"
AFTER="$(cookie JSESSIONID s)"
check "the session id changes at login" test -n "$AFTER" -a "$BEFORE" != "$AFTER"

# ---------------------------------------------------------------- T3.4
echo "== T3.4 remember-me can be revoked"
remember_works() { # remember_works <token value>  (a browser that only has the cookie)
  rm -f replay
  get replay /document_upload.jsp -H "Cookie: remember_token=$1"
  is 200
}
login r "$ED" "$PW" remember=true
OLD="$(cookie remember_token r)"
check "remember-me sets a cookie" test -n "$OLD"
check "the cookie signs a new browser in" remember_works "$OLD"
NEW="$(cookie remember_token replay)"
check "the token is rotated on use" test -n "$NEW" -a "$NEW" != "$OLD"
refresh_token replay /document_upload.jsp
post replay /AuthController action=logout
remember_works "$NEW"
check "after logout the cookie no longer signs in" redirects /login.jsp
login r "$ED" "$PW" remember=true
OLD="$(cookie remember_token r)"
refresh_token r /document_upload.jsp
PW2='T7-Regress!pass2'
post r /UserController action=updateProfile "username=t7d$SFX" "email=$ED" "currentPassword=$PW" "newPassword=$PW2"
check "D changes the password" redirects updateSuccess=1
remember_works "$OLD"
check "after a password change the old cookie no longer signs in" redirects /login.jsp

skip "OTP and password reset by e-mail (needs a real SMTP account)"

# ---------------------------------------------------------------- cleanup
echo "== cleanup"
for id in "$IDA" "$IDB" "$IDC" "$IDD"; do
  post admin /AdminController action=deleteUser "user_id=$id"
  check "test account $id deleted" deleted_without_error
done
check "a deleted account cannot sign in" login_refused "$EA" "$PW"

# ---------------------------------------------------------------- T3.5 (last: it uses up attempts)
echo "== T3.5 login throttle"
for attempt in 1 2 3 4 5; do login t "nobody$SFX@example.test" wrong; done
check "5 wrong passwords are answered normally" redirects error=invalid_credentials
login t "nobody$SFX@example.test" wrong
check "the 6th within a minute is throttled" redirects error=too_many_attempts

echo
echo "$PASSED passed, $FAILED failed, $SKIPPED skipped"
[ "$FAILED" -eq 0 ]
