#!/usr/bin/env bash
# One-time VM setup: a restricted account for CI deploys, plus SSH hardening.
# Run on the VM as root, passing the CI key's PUBLIC half:
#   sudo bash setup-deploy-access.sh "ssh-ed25519 AAAA... comment"
# Safe to run again.
set -euo pipefail

PUBKEY="${1:?usage: sudo bash $0 \"ssh-ed25519 AAAA... comment\"}"

# CI gets its own account instead of the image's admin user (which has full
# sudo): a leaked CI key can then replace the API jar and restart the API, but
# cannot take over the machine. It can still run code as the API user, so the
# key stays a real secret.
id deploy >/dev/null 2>&1 ||
  useradd --system --create-home --home-dir /home/deploy --shell /bin/bash deploy

install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
# "restrict" turns off forwarding and terminal allocation for this key.
printf 'restrict %s\n' "$PUBKEY" >/home/deploy/.ssh/authorized_keys
chown deploy:deploy /home/deploy/.ssh/authorized_keys
chmod 600 /home/deploy/.ssh/authorized_keys

# deploy writes the jar; the API account only reads it.
chown -R deploy:fantulia /opt/fantulia
chmod 755 /opt/fantulia

# The single root command CI may run. visudo checks the syntax first, because a
# broken sudoers file locks everyone out of sudo.
rule="$(mktemp)"
echo 'deploy ALL=(root) NOPASSWD: /usr/bin/systemctl restart fantulia-api' >"$rule"
visudo -cf "$rule"
install -m 440 -o root -g root "$rule" /etc/sudoers.d/fantulia-deploy
rm -f "$rule"

# Keys only. sshd keeps the first value it reads and these drop-ins are read in
# name order, hence the 00- prefix.
printf 'PasswordAuthentication no\nKbdInteractiveAuthentication no\n' \
  >/etc/ssh/sshd_config.d/00-fantulia.conf
sshd -t
systemctl try-reload-or-restart ssh

# Bans addresses that keep failing to log in (port 22 is open to the internet
# because CI runners have no fixed address).
DEBIAN_FRONTEND=noninteractive apt-get update -qq
DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=l apt-get install -y -qq fail2ban
systemctl enable --now fail2ban

echo "--- check"
sshd -T | grep -E '^passwordauthentication'
sudo -l -U deploy | tail -1
sleep 3
fail2ban-client status sshd | head -1
