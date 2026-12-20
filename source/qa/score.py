import csv
from collections import Counter
records=list(csv.DictReader(open('external-predictions.csv')))
for mode in ['linear','hold']:
 print(mode)
 c=Counter()
 for r in records:
  c[(r['positive'],r[mode]!='NONE')]+=1
  c[(r['event'],r[mode])]+=1
 print(c)
 tp,fn,fp,tn=[c[k] for k in [('1',True),('1',False),('0',True),('0',False)]]
 print(f'{tp=} {fn=} {fp=} {tn=} sensitivity {tp/(tp+fn):.2%} FPR {fp/(fp+tn):.2%}')
