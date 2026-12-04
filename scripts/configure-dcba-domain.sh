#!/usr/bin/env bash
set -eu

domain=dcba.duskink.com
webroot=/var/www/dcba-acme
# Load after the existing virtual hosts to preserve the default certificate for IP clients.
site=/etc/nginx/sites-enabled/zz-dcba-domain.conf
legacy=/etc/nginx/conf.d/dcba-domain.conf
cert="/etc/letsencrypt/live/$domain"
exec 9>/opt/dcba/deploy.lock
flock 9
export PATH="$PATH:/snap/bin"
if ! command -v certbot >/dev/null; then
  apt-get update -qq
  DEBIAN_FRONTEND=noninteractive apt-get install -y -qq certbot
fi
curl -fsS http://127.0.0.1:8080/api/auth/csrf >/dev/null
install -d -m 755 "$webroot/.well-known/acme-challenge"
work=$(mktemp -d)
if [[ -e "$site" ]]; then cp "$site" "$work/previous"; fi
if [[ -e "$legacy" ]]; then
  mv "$legacy" "$work/legacy"
  cp "$work/legacy" "$site"
fi
committed=false
cleanup() {
  if [[ "$committed" != true ]]; then
    if [[ -e "$work/previous" ]]; then cp "$work/previous" "$site"; else rm -f "$site"; fi
    if [[ -e "$work/legacy" ]]; then cp "$work/legacy" "$legacy"; fi
    nginx -t && systemctl reload nginx
  fi
  rm -rf "$work"
}
trap cleanup EXIT
cat > "$work/http" <<'NGINX'
server {
    listen 80;
    server_name dcba.duskink.com;

    location ^~ /.well-known/acme-challenge/ {
        root /var/www/dcba-acme;
        try_files $uri =404;
    }
    location / {
        return 301 https://dcba.duskink.com$request_uri;
    }
}
NGINX
if [[ ! -e "$site" ]]; then
  install -m 644 "$work/http" "$site"
  nginx -t
  systemctl reload nginx
fi
printf dcba > "$webroot/.well-known/acme-challenge/dcba-setup"
[[ "$(curl -fsS --retry 5 --retry-all-errors --retry-delay 1 -H "Host: $domain" http://127.0.0.1/.well-known/acme-challenge/dcba-setup)" == dcba ]]
rm -f "$webroot/.well-known/acme-challenge/dcba-setup"
certbot certonly --webroot --webroot-path "$webroot" --cert-name "$domain" -d "$domain" \
  --non-interactive --agree-tos --keep-until-expiring --register-unsafely-without-email
cat "$work/http" > "$work/site"
cat >> "$work/site" <<'NGINX'

server {
    listen 443 ssl;
    server_name dcba.duskink.com;

    ssl_certificate /etc/letsencrypt/live/dcba.duskink.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/dcba.duskink.com/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto https;
    }
}
NGINX
test -s "$cert/fullchain.pem"
install -m 644 "$work/site" "$site"
nginx -t
systemctl reload nginx
curl -fsS --retry 5 --retry-all-errors --retry-delay 1 --resolve "$domain:443:127.0.0.1" "https://$domain/guides/slow-writes.html" >/dev/null
curl -fsS --retry 5 --retry-all-errors --retry-delay 1 --connect-to 54.117.6.194:443:127.0.0.1:443 https://54.117.6.194/guides/slow-writes.html >/dev/null
install -d /etc/letsencrypt/renewal-hooks/deploy
printf '#!/bin/sh\nnginx -t && systemctl reload nginx\n' > /etc/letsencrypt/renewal-hooks/deploy/dcba-nginx-reload
chmod 755 /etc/letsencrypt/renewal-hooks/deploy/dcba-nginx-reload
committed=true
if systemctl cat certbot.timer >/dev/null 2>&1; then
  systemctl enable --now certbot.timer
fi
