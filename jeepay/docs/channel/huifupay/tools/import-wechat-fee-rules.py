"""Read the official XLSX and regenerate the matching Java/Vue JSON dictionaries.
Usage: python3 import-wechat-fee-rules.py /path/to/微信费率规则ID.xlsx
No workbook is edited. Merged cells are expanded only over their declared ranges.
"""
from pathlib import Path
import sys, json, re, hashlib, zipfile, xml.etree.ElementTree as ET
SOURCE='https://cloudpnrcdn.oss-cn-shanghai.aliyuncs.com/opps/api/prod/download_file/%E5%BE%AE%E4%BF%A1%E8%B4%B9%E7%8E%87%E8%A7%84%E5%88%99ID.xlsx'
ROOT=Path(__file__).resolve().parents[5]
ns={'m':'http://schemas.openxmlformats.org/spreadsheetml/2006/main'}
path=Path(sys.argv[1])
with zipfile.ZipFile(path) as archive:
    strings=[''.join(node.itertext()) for node in ET.fromstring(archive.read('xl/sharedStrings.xml')).findall('m:si',ns)]
    sheet=ET.fromstring(archive.read('xl/worksheets/sheet1.xml'))
    cells={}
    for cell in sheet.findall('m:sheetData/m:row/m:c',ns):
        value=cell.find('m:v',ns)
        cells[cell.attrib['r']]=strings[int(value.text)] if value is not None and cell.attrib.get('t')=='s' else value.text if value is not None else ''
    for merge in sheet.findall('m:mergeCells/m:mergeCell',ns):
        first,last=merge.attrib['ref'].split(':');col,start=re.fullmatch(r'([A-Z]+)(\d+)',first).groups();endcol,end=re.fullmatch(r'([A-Z]+)(\d+)',last).groups()
        if col==endcol:
            for row in range(int(start),int(end)+1):cells[f'{col}{row}']=cells.get(first,'')
    groups={};rows=0
    for number in range(3,1+max(int(re.sub('[A-Z]','',key)) for key in cells)):
        scene,fee_type,subject,code,industry,detail=[cells.get(f'{col}{number}','').strip() for col in 'BCDEFG']
        if not re.fullmatch(r'\d{3}',code):continue
        scenes=re.findall(r'(\d+)[、]',scene)
        assert scenes and subject and industry and fee_type,(number,scene,subject)
        key=(code,subject,tuple(scenes),fee_type)
        group=groups.setdefault(key,{'value':code,'subject':subject,'scenes':scenes,'feeType':fee_type,'industry':industry,'details':[]})
        if detail and detail not in group['details']:group['details'].append(detail)
        rows+=1
    data={'source':SOURCE,'sourceSha256':hashlib.sha256(path.read_bytes()).hexdigest(),'sourceRows':rows,'rules':list(groups.values())}
    text=json.dumps(data,ensure_ascii=False,indent=2)+'\n'
    for target in [ROOT/'jeepay-ui/shared/data/huifupay-wechat-fee-rules.json',ROOT/'jeepay/jeepay-core/src/main/resources/applyment/protocol/huifupay-wechat-fee-rules.json']:
        target.write_text(text)
    print(f'Imported {rows} official rows into {len(groups)} scene/subject rule groups; both dictionaries match.')
