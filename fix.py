# fix.py — починит generate_laba5_variant1.py
from pathlib import Path

path = "generate_laba5_variant1.py"
text = Path(path).read_text(encoding="utf-8")

marker = 'OVERRIDES["run.md"] = '
pos = text.find(marker)

if pos == -1:
    print("Маркер не найден — файл уже починен или сильно повреждён.")
    raise SystemExit(1)

head = text[:pos]

missing = [
    'OVERRIDES["run.md"] = "ЛР No5 - Вариант 1 (Достижения)"',
    '',
    '# ============================================================',
    '# 7. СБОРКА ИТОГОВОЙ СТРУКТУРЫ',
    '# ============================================================',
    'final_files = {}',
    '',
    'for path, content in V3_FILES.items():',
    '    if any(path.startswith(p) for p in DELETE_PREFIXES):',
    '        continue',
    '    new_path = path',
    '    new_content = content',
    '    for old, new in TEXT_REPLACES:',
    '        new_path = new_path.replace(old, new)',
    '        new_content = new_content.replace(old, new)',
    '    final_files[new_path] = new_content',
    '',
    'for path, content in OVERRIDES.items():',
    '    final_files[path] = content',
    '',
    'def main():',
    '    base = Path(".")',
    '    print(f"Генерация ({len(final_files)} файлов)...")',
    '    old_sub = base / "subscription-service"',
    '    if old_sub.exists():',
    '        import shutil',
    '        shutil.rmtree(old_sub)',
    '        print("  [-] subscription-service/ (удалён)")',
    '    for rel, content in final_files.items():',
    '        p = base / rel',
    '        p.parent.mkdir(parents=True, exist_ok=True)',
    '        p.write_text(content, encoding="utf-8", newline="\\n")',
    '        print(f"  [+] {rel}")',
    '    sh = base / "test_all_lab5.sh"',
    '    if sh.exists():',
    '        sh.chmod(0o755)',
    '    print(f"\\nГотово. Файлов: {len(final_files)}")',
    '',
    'if __name__ == "__main__":',
    '    main()',
]

new_text = head + "\n".join(missing) + "\n"
Path(path).write_text(new_text, encoding="utf-8")

print(f"Готово. Новый размер: {len(new_text.splitlines())} строк")
print("Теперь запусти: python generate_laba5_variant1.py")