# Publishes the current commit to the PUBLIC repo (free GitHub Actions minutes) as one clean snapshot commit.
# The public history only ever contains these snapshots, never the files below (server address and login, release
# and upload tooling), so nothing private leaks from older commits. The private repo keeps the full history.
# Usage (from anywhere): powershell -NoProfile -ExecutionPolicy Bypass -File <source>\tools\ci\publish-public.ps1
# A commit message containing [ios] also runs the iOS (Mac) job there, as in the private repo.
$ErrorActionPreference = 'Stop'
$private = @('AI-PROJECT-PROMPT.md', 'HOW-TO-USE-THE-PROMPT.md', 'tools/release')
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$git = if (Get-Command git -ErrorAction SilentlyContinue) { 'git' } else { 'E:\REA\tools\mingit\cmd\git.exe' }
function Invoke-Git { $out = & $git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "git $args failed" }; $out }

if (Invoke-Git status --porcelain) { throw 'Commit your changes first: the snapshot is made from the last commit.' }
$index = Join-Path $repo ".git\public-index-$PID" # inside the repo: nothing written elsewhere
$env:GIT_INDEX_FILE = $index
try {
    Invoke-Git read-tree HEAD | Out-Null
    Invoke-Git rm -r --cached --quiet --ignore-unmatch -- @private | Out-Null
    $tree = Invoke-Git write-tree
} finally {
    Remove-Item Env:GIT_INDEX_FILE
    Remove-Item $index -ErrorAction SilentlyContinue
}
$head = Invoke-Git rev-parse --short HEAD
$subject = Invoke-Git log -1 --format=%s HEAD
$parent = & $git -C $repo rev-parse -q --verify refs/heads/public
$parentArgs = if ($parent) { @('-p', $parent) } else { @() }
$commit = Invoke-Git commit-tree $tree @parentArgs -m "$subject (snapshot of $head)"
Invoke-Git push public "${commit}:refs/heads/main"
Invoke-Git update-ref refs/heads/public $commit | Out-Null # only once it is on GitHub
Write-Host "Published $head as $($commit.Substring(0, 7)) to the public repo."
