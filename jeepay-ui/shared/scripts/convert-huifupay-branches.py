"""只读取 Excel 编码列，转换为前端按需加载字典；不执行公式或修改工作簿。
用法：python3 shared/scripts/convert-huifupay-branches.py 银行支行编码.xlsx
"""
import json
import sys
import zipfile
from pathlib import Path
from xml.etree import ElementTree as ET

NS = {'m': 'http://schemas.openxmlformats.org/spreadsheetml/2006/main'}
with zipfile.ZipFile(sys.argv[1]) as archive:
    strings = [''.join(node.itertext()) for node in ET.fromstring(archive.read('xl/sharedStrings.xml')).findall('m:si', NS)]
    rows = ET.fromstring(archive.read('xl/worksheets/sheet1.xml')).findall('m:sheetData/m:row', NS)
    result = []
    for row in rows:
        cells = {}
        for cell in row:
            column = ''.join(c for c in cell.get('r', '') if c.isalpha())
            value = cell.find('m:v', NS)
            text = '' if value is None else value.text
            cells[column] = strings[int(text)] if cell.get('t') == 's' else text
        values = [cells.get(col, '').strip() for col in 'ABCD']
        if row.get('r') == '1':
            assert values == ['联行号', '联行名称', '总行银行号', '总行银行名称'], values
            continue
        if not any(values):
            continue
        assert all(values) and len(values[0]) == 12 and len(values[2]) == 8 and values[2].isdigit(), (row.get('r'), values)
        result.append(values)
output = Path(__file__).resolve().parents[1] / 'data/huifupay-bank-branches.json'
output.write_text(json.dumps(result, ensure_ascii=False, separators=(',', ':')) + '\n', encoding='utf-8')
print(f'{len(result)} 条支行已写入 {output.name}，联行号/总行银行号均保留字符串')
