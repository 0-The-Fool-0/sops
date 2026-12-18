#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
commit=f2369529433374a01b864b6fa1499ad894756f53
if [[ ! -d eShop ]]; then
  tmp=$(mktemp -d)
  curl -fsSL --retry 3 "https://codeload.github.com/dotnet/eShop/tar.gz/$commit" -o "$tmp/shop.tar.gz"
  echo "e899c2471a5114d4feb41f9da479465469b9eae2bd0dd195f3d12b6e72e32b75  $tmp/shop.tar.gz" | sha256sum -c -
  tar xzf "$tmp/shop.tar.gz" -C "$tmp"
  mv "$tmp/eShop-$commit" eShop
fi
lib=eShop/src/Identity.API/wwwroot/lib
for path in bootstrap@5.2.3/dist/css/bootstrap.min.css bootstrap@5.2.3/dist/js/bootstrap.bundle.min.js jquery@3.6.3/dist/jquery.slim.min.js; do
  file="$lib/${path%%@*}/${path#*/}"
  if [[ ! -s "$file" ]]; then
    mkdir -p "$(dirname "$file")"
    curl -fsSL --retry 3 "https://cdn.jsdelivr.net/npm/$path" -o "$file.tmp"
    mv "$file.tmp" "$file"
  fi
done
if patch --batch --forward --dry-run -s -p1 -d eShop <catalog.patch >/dev/null; then
  patch --batch --forward -s -p1 -d eShop <catalog.patch
elif ! patch --batch --reverse --dry-run -s -p1 -d eShop <catalog.patch >/dev/null; then
  echo 'Изменения Catalog API расходятся с catalog.patch. Проверьте исходники.' >&2
  exit 1
fi
