# 把随标的源码与文档发布到 GitHub 公开仓库。
# 本地保留的课堂标注数据（提取结果、随标项目、二标 EAF 等）不会进入公开仓库。
# 用法：powershell -ExecutionPolicy Bypass -File scripts/publish.ps1
param([string]$Repo='liyu-1028/elan-suibiao')

$ErrorActionPreference='Stop'
Set-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)

if (git branch --list publish) { git branch -D publish | Out-Null }
git checkout --orphan publish
git rm -r --cached . -q
git add .gitignore README.md docs scripts
git add suibiao/README.md suibiao/src suibiao/elan-7.1-windows
git add suibiao/SuiBiaoLive.exe suibiao/SuiBiaoPanel.jar suibiao/suibiao-elan-7.1-windows.zip
git commit -q -m '发布：随标 ELAN 联动标注助手' -m '包含源码、构建脚本、使用说明、界面预览图与可分发的 Windows 版本。'
git push --force origin publish:main
git checkout -f main
git branch -D publish | Out-Null

Write-Output "已发布到 https://github.com/$Repo"
