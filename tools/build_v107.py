"""1.0.7 数据：暮苏词典 musu.json、格言 maxims.txt、中国彝族通史 tongshi/v1..v4.json 与 tongshi_qs.json。
用法: python3 tools/build_v107.py <暮苏词txt> <尔比md> <通史md目录(含 中国彝族通史_第N卷.md)>"""
import re, json, sys, random, os
A = 'app/src/main/assets/'
random.seed(2027)
# ---- 暮苏词典：暮苏彝文词（拼音）：中文释义 ----
rows = []
for l in open(sys.argv[1], encoding='utf-8-sig').read().split('\n'):
    m = re.match(r'^(\S+?)（([^）]*)）：(.*)$', l.strip())
    if m: rows.append([m.group(1), m.group(2).split(), m.group(3).strip()])
json.dump(rows, open(A + 'musu.json', 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
print('musu', len(rows), sum(1 for r in rows if not r[2]), 'without meaning')
# ---- 格言（彝族尔比 16926 句）----
ms = [l.strip() for l in open(sys.argv[2], encoding='utf-8').read().split('\n') if re.search(r'[\ua000-\ua48c]', l)]
open(A + 'maxims.txt', 'w', encoding='utf-8').write('\n'.join(ms))
print('maxims', len(ms))
# ---- 中国彝族通史 ----
HEAD = [('编', r'^第[一二三四五六七八九十]+编[ 　]\S'), ('章', r'^第[一二三四五六七八九十百]+章[ 　]\S'), ('节', r'^第[一二三四五六七八九十百]+节[ 　]\S')]
TERMS = '彝族 南诏 大理国 土司 改土归流 洪武 明朝 清朝 元朝 唐朝 汉朝 秦朝 蜀汉 诸葛亮 孟获 乌蛮 白蛮 滇池 乌蒙 水西 奢香 安邦彦 贵州 云南 四川 凉山 毕摩 火把节 红军 长征 辛亥革命 抗日战争 龙云 卢汉 彝文 六祖 笃慕 爨氏 夜郎 滇国 哀牢 君长 部落 奴隶制 封建 领主 黑彝 白彝 家支 方言 君长国 土知府 土司制度 尼能 实索 阿普笃慕 武德 贞观 开元 天宝 皮罗阁 阁罗凤 异牟寻 段思平 蒙舍诏 洱海 昆明 成都 重庆 民国 国民党 共产党 土地改革 民主改革 自治州 自治县 彝语 古籍 宗教'.split()
bank = []
for v in (1, 2, 3, 4):
    L = [l.strip() for l in open(os.path.join(sys.argv[3], '中国彝族通史_第%d卷.md' % v), encoding='utf-8').read().split('\n')]
    _idx = [i for i, l in enumerate(L) if re.search(r'……\s*[（(]\d+[）)]', l)]
    last_toc = max([i for i in _idx if i < _idx[0] + 400] or [0])
    items = []; cur = None
    for l in L[last_toc + 1:]:
        if not l or re.fullmatch(r'[\d\s·\-—]+', l): continue
        lv = None
        if len(l) <= 40 and '……' not in l and '…' not in l:
            for k, (n, p) in enumerate(HEAD):
                if re.match(p, l) and '负责' not in l: lv = k; break
        if lv is not None: cur = dict(lv=lv, t=re.sub(r'\s+', ' ', l), text=[]); items.append(cur)
        elif cur is not None: cur['text'].append(l)
    for it in items: it['text'] = '\n'.join(it['text'])
    items = [it for it in items if it['text'] or it['lv'] < 2]
    os.makedirs(A + 'tongshi', exist_ok=True)
    json.dump(items, open(A + 'tongshi/v%d.json' % v, 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
    print('vol', v, len(items), sum(len(i['text']) for i in items))
    # ---- 出题 ----
    paras = [p for it in items for p in it['text'].split('\n') if len(p) > 30]
    def sents(p): return [s.strip() + '。' for s in re.split(r'[。！？]', p) if 12 <= len(s.strip()) <= 70]
    allS = [s for p in paras for s in sents(p)]
    def term_in(s):
        ts = [t for t in TERMS if t in s]
        return max(ts, key=len) if ts else None
    def blank(s):
        t = term_in(s)
        if t: return s.replace(t, '＿＿', 1), t
        m = re.search(r'\d{2,4}', s)
        return (s[:m.start()] + '＿＿' + s[m.end():], m.group()) if m else (None, None)
    def opts(ans, pool, n=4):
        o = [ans]
        while len(o) < n:
            x = random.choice(pool)
            if x not in o: o.append(x)
        random.shuffle(o); return o, o.index(ans)
    pool_t = TERMS
    def q(t, prompt, shown, options, ans, expl, tag='ts%d' % v): bank.append(dict(tag=tag, type=t, prompt=prompt, shown=shown, options=options, ans=ans, expl=expl))
    def choice(s, prompt, tag='ts%d' % v):
        b, a = blank(s)
        if not b: return False
        pool = pool_t if not a.isdigit() else [str(int(a) + d) for d in (-10, -5, 5, 10, 50, 100, 3) if int(a) + d > 0]
        if len(pool) < 3: return False
        o, i = opts(a, pool); q(0, prompt, b, o, i, '原句：' + s, tag); return True
    def judge(s, prompt, tag='ts%d' % v):
        if random.random() < 0.5: q(2, prompt, s, ['正确', '错误'], 0, '原句正确', tag); return True
        b, a = blank(s)
        if not b: return False
        alt = random.choice([t for t in pool_t if t != a]) if not a.isdigit() else str(int(a) + random.choice([-30, -10, 10, 30]))
        q(2, prompt, b.replace('＿＿', alt, 1), ['正确', '错误'], 1, '原句：' + s, tag); return True
    def fill(s, prompt, tag='ts%d' % v):
        b, a = blank(s)
        if not b: return False
        q(7, prompt, b, [a], 0, '原句：' + s, tag); return True
    for kind, fn, prompt, n in ((0, choice, '选择题：根据《中国彝族通史》，＿＿处应填什么？', 40), (1, judge, '判断：下面的说法是否正确？', 40), (2, fill, '填空题：根据《中国彝族通史》，补全句子（输入＿＿处的词）', 40)):
        c = 0
        while c < n:
            if fn(random.choice(allS), prompt): c += 1
    # 短文阅读：一段 4~6 句话 + 选择/判断/填空/理解/逻辑
    done = 0; tries = 0
    while done < 15 and tries < 400:
        tries += 1
        p = random.choice(paras); ss = sents(p)
        if len(ss) < 4: continue
        ss = ss[:6]; passage = ''.join(ss)
        if not (120 <= len(passage) <= 340): continue
        ks = [s for s in ss if blank(s)[0]]
        if len(ks) < 3: continue
        head = '【短文】' + passage + '\n\n'
        t = 'ts%d' % v
        n0 = len(bank)
        if not choice(ks[0], '短文阅读·选择题：根据短文，＿＿处应填什么？', t): continue
        bank[-1]['shown'] = head + '【问题】' + bank[-1]['shown']
        if not judge(ks[1], '短文阅读·判断题：下面的说法是否符合短文？', t): bank[:] = bank[:n0]; continue
        bank[-1]['shown'] = head + '【问题】' + bank[-1]['shown']
        if not fill(ks[2], '短文阅读·填空题：根据短文，补全句子（输入＿＿处的词）', t): bank[:] = bank[:n0]; continue
        bank[-1]['shown'] = head + '【问题】' + bank[-1]['shown']
        others = [s for s in random.sample(allS, 30) if s not in ss][:3]
        o, i = opts(ss[1], others)
        q(0, '短文阅读·理解题：下面哪一句出自这篇短文？', head + '【问题】请选择', o, i, '短文第 2 句：' + ss[1], t)
        tri = random.sample(range(len(ss)), 3); tri_sorted = sorted(tri)
        lab = 'ABC'; order = random.sample(range(3), 3)  # 展示顺序
        shown3 = '\n'.join('%s. %s' % (lab[k], ss[tri[order[k]]]) for k in range(3))
        correct = '→'.join(lab[k] for k in sorted(range(3), key=lambda k: tri[order[k]]))
        perms = {'→'.join(p) for p in [('A', 'B', 'C'), ('A', 'C', 'B'), ('B', 'A', 'C'), ('B', 'C', 'A'), ('C', 'A', 'B'), ('C', 'B', 'A')]}
        ol = [correct] + random.sample(sorted(perms - {correct}), 3); random.shuffle(ol)
        q(0, '短文阅读·逻辑题：下面三句话在短文中的先后顺序是？', head + '【问题】' + shown3, ol, ol.index(correct), '按原文顺序：' + correct, t)
        done += 1
    print('  passages', done)
json.dump(bank, open(A + 'tongshi_qs.json', 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
print('questions', len(bank))
