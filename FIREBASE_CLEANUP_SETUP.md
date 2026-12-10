# Pending email account cleanup (no scheduled billing)

The app removes an unverified email/password account after 30 days when that account's
owner next tries to sign in. This uses Firebase Authentication from the app and does not
need Cloud Functions, Cloud Scheduler, or a billing-plan upgrade.

This is opportunistic cleanup: accounts whose owners never return remain in Firebase
Authentication until the owner attempts sign-in. Firebase cannot automatically delete
all inactive users on a free project without a scheduled trusted backend.

New users' Firestore profiles are created only after verified sign-in. The rules in
`firestore.rules` also require a verified email for access to a user's profile and tasks.
Ask the Firebase project owner to deploy the rules to their project if they have not
already done so. Rules deployment does not require enabling Blaze.
