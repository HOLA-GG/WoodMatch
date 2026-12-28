# Cargar con: source scripts/use-node.sh
woodmatch_toolchain_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)/.toolchain/node_modules/.bin"
if [[ -x "$woodmatch_toolchain_dir/node" && -x "$woodmatch_toolchain_dir/npm" ]]; then
    export PATH="$woodmatch_toolchain_dir:$PATH"
else
    printf '%s\n' "Instala primero Node y npm como se indica en README.md." >&2
    unset woodmatch_toolchain_dir
    return 1
fi
unset woodmatch_toolchain_dir
