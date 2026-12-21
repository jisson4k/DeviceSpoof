#!/usr/bin/env python3
"""Adds the exact hardware fingerprint (SoC, GPU, screen, density, RAM, cores) to every model in
app/src/main/assets/models.json. Known devices use their real specs; older ones get a spec that
matches their era and brand. Run: python3 tools/gen_hw.py"""
import json, os

P = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'assets', 'models.json')

def H(maker, soc, gpu, screen, dens, ram, cores=8):
    return dict(socManufacturer=maker, socModel=soc, gpu=gpu, screen=screen, density=str(dens), ramGb=str(ram), cores=str(cores))

AG = 'Apple GPU'
KNOWN = {
    # Apple
    'iPhone18,2': H('Apple', 'A19 Pro', AG, '1320x2868', 3, 12, 6),
    'iPhone18,1': H('Apple', 'A19 Pro', AG, '1206x2622', 3, 12, 6),
    'iPhone18,4': H('Apple', 'A19 Pro', AG, '1260x2736', 3, 12, 6),
    'iPhone18,3': H('Apple', 'A19', AG, '1206x2622', 3, 8, 6),
    'iPhone17,5': H('Apple', 'A18', AG, '1170x2532', 3, 8, 6),
    'iPhone17,2': H('Apple', 'A18 Pro', AG, '1320x2868', 3, 8, 6),
    'iPhone17,1': H('Apple', 'A18 Pro', AG, '1206x2622', 3, 8, 6),
    'iPhone17,4': H('Apple', 'A18', AG, '1290x2796', 3, 8, 6),
    'iPhone17,3': H('Apple', 'A18', AG, '1179x2556', 3, 8, 6),
    'iPhone16,2': H('Apple', 'A17 Pro', AG, '1290x2796', 3, 8, 6),
    'iPhone16,1': H('Apple', 'A17 Pro', AG, '1179x2556', 3, 8, 6),
    # Samsung
    'pa3q': H('QTI', 'SM8750', 'Adreno (TM) 830', '1080x2340', 2.625, 12),
    'pa1q': H('QTI', 'SM8750', 'Adreno (TM) 830', '1080x2340', 2.625, 12),
    'psq': H('QTI', 'SM8750', 'Adreno (TM) 830', '1080x2340', 2.625, 12),
    'e3q': H('QTI', 'SM8650', 'Adreno (TM) 750', '1080x2340', 2.625, 12),
    'a56x': H('Samsung', 's5e8855', 'Samsung Xclipse 540', '1080x2340', 2.625, 8),
    'a36xq': H('QTI', 'SM6475', 'Adreno (TM) 710', '1080x2340', 2.625, 6),
    'essi': H('Samsung', 's5e8835', 'Mali-G68', '1080x2340', 2.625, 8),
    'a50s': H('Samsung', 'exynos9611', 'Mali-G72', '1080x2340', 2.625, 4),
    'a20e': H('Samsung', 'exynos7884', 'Mali-G71', '720x1560', 2, 3),
    'm32': H('Mediatek', 'MT6769V', 'Mali-G52 MC2', '1080x2400', 2.625, 6),
    'beyond2': H('Samsung', 'exynos9820', 'Mali-G76', '1080x2280', 2.625, 8),
    'a52q': H('QTI', 'SM7125', 'Adreno (TM) 618', '1080x2400', 2.625, 6),
    'star2qltechn': H('QTI', 'SDM845', 'Adreno (TM) 630', '1080x2220', 2.625, 6),
    'a71': H('QTI', 'SM7150', 'Adreno (TM) 618', '1080x2400', 2.625, 6),
    'j6primelte': H('QTI', 'SDM450', 'Adreno (TM) 506', '720x1480', 2, 3),
    'z3s': H('Samsung', 'exynos990', 'Mali-G77', '1080x2400', 2.625, 12),
    # Google
    'cubs': H('Google', 'Tensor G6', 'PowerVR D-Series DXT-48-1536', '1080x2424', 2.625, 12),
    'grizzly': H('Google', 'Tensor G6', 'PowerVR D-Series DXT-48-1536', '1080x2410', 2.625, 16),
    'kodiak': H('Google', 'Tensor G6', 'PowerVR D-Series DXT-48-1536', '1080x2404', 2.625, 16),
    'yogi': H('Google', 'Tensor G6', 'PowerVR D-Series DXT-48-1536', '1080x2364', 2.625, 16),
    'frankel': H('Google', 'Tensor G5', 'PowerVR D-Series DXT-48-1536', '1080x2424', 2.625, 12),
    'blazer': H('Google', 'Tensor G5', 'PowerVR D-Series DXT-48-1536', '1080x2410', 2.625, 16),
    'mustang': H('Google', 'Tensor G5', 'PowerVR D-Series DXT-48-1536', '1080x2404', 2.625, 16),
    'rango': H('Google', 'Tensor G5', 'PowerVR D-Series DXT-48-1536', '1080x2364', 2.625, 16),
    'stallion': H('Google', 'Tensor G4', 'Mali-G715', '1080x2424', 2.625, 8),
    'tokay': H('Google', 'Tensor G4', 'Mali-G715', '1080x2424', 2.625, 12),
    'caiman': H('Google', 'Tensor G4', 'Mali-G715', '1080x2410', 2.625, 16),
    'komodo': H('Google', 'Tensor G4', 'Mali-G715', '1080x2404', 2.625, 16),
    'comet': H('Google', 'Tensor G4', 'Mali-G715', '1080x2364', 2.625, 16),
    'tegu': H('Google', 'Tensor G4', 'Mali-G715', '1080x2424', 2.625, 8),
    'shiba': H('Google', 'Tensor G3', 'Mali-G715', '1080x2400', 2.625, 8),
    'husky': H('Google', 'Tensor G3', 'Mali-G715', '1008x2244', 2.625, 12),
    'akita': H('Google', 'Tensor G3', 'Mali-G715', '1080x2400', 2.625, 8),
    'lynx': H('Google', 'Tensor G2', 'Mali-G710', '1080x2400', 2.625, 8),
    'sargo': H('QTI', 'SDM670', 'Adreno (TM) 615', '1080x2220', 2.75, 4),
    'taimen': H('QTI', 'MSM8998', 'Adreno (TM) 540', '1440x2880', 3.5, 4),
    'crosshatch': H('QTI', 'SDM845', 'Adreno (TM) 630', '1440x2960', 3.5, 4),
    'bullhead': H('QTI', 'MSM8992', 'Adreno (TM) 418', '1080x1920', 2.625, 2, 6),
    'marlin': H('QTI', 'MSM8996', 'Adreno (TM) 530', '1440x2560', 3.5, 4, 4),
    'angler': H('QTI', 'MSM8994', 'Adreno (TM) 430', '1440x2560', 3.5, 3),
    'shamu': H('QTI', 'APQ8084', 'Adreno (TM) 420', '1440x2560', 3.5, 3, 4),
    'hammerhead': H('QTI', 'MSM8974', 'Adreno (TM) 330', '1080x1920', 3, 2, 4),
    # Xiaomi / Redmi
    'dada': H('QTI', 'SM8750', 'Adreno (TM) 830', '1200x2670', 3, 12),
    'xuanyuan': H('QTI', 'SM8750', 'Adreno (TM) 830', '1440x3200', 3.5, 16),
    'monet': H('QTI', 'SM7250', 'Adreno (TM) 620', '1080x2400', 2.75, 6),
    'apollo': H('QTI', 'SM8250', 'Adreno (TM) 650', '1080x2400', 2.75, 8),
    'platina': H('QTI', 'SDM660', 'Adreno (TM) 512', '1080x2280', 2.75, 4),
    'umi': H('QTI', 'SM8250', 'Adreno (TM) 650', '1080x2340', 2.75, 8),
    'equuleus': H('QTI', 'SDM845', 'Adreno (TM) 630', '1080x2248', 2.75, 6),
    'dipper': H('QTI', 'SDM845', 'Adreno (TM) 630', '1080x2248', 2.75, 6),
    'polaris': H('QTI', 'SDM845', 'Adreno (TM) 630', '1080x2160', 2.75, 6),
    'jason': H('QTI', 'SDM660', 'Adreno (TM) 512', '1080x1920', 3, 4),
    'daisy_sprout': H('QTI', 'MSM8953', 'Adreno (TM) 506', '1080x2280', 2.75, 3),
    'cannon': H('Mediatek', 'MT6853', 'Mali-G57 MC3', '1080x2400', 2.75, 4),
    'onc': H('QTI', 'SDM632', 'Adreno (TM) 506', '720x1520', 2, 3),
    'angelica': H('Mediatek', 'MT6762G', 'PowerVR Rogue GE8320', '720x1600', 2, 2),
    'dandelion': H('Mediatek', 'MT6762G', 'PowerVR Rogue GE8320', '720x1600', 2, 2),
    'pine': H('QTI', 'SDM439', 'Adreno (TM) 505', '720x1520', 2, 2),
    'raphael': H('QTI', 'SM8150', 'Adreno (TM) 640', '1080x2340', 2.75, 6),
    'tulip': H('QTI', 'SDM636', 'Adreno (TM) 509', '1080x2280', 2.75, 4),
    'cactus': H('Mediatek', 'MT6762', 'PowerVR Rogue GE8320', '720x1440', 2, 2),
    # Huawei / Honor
    'HWEML': H('HiSilicon', 'Kirin970', 'Mali-G72', '1080x2240', 3, 6),
    'HWALP': H('HiSilicon', 'Kirin970', 'Mali-G72', '1080x2160', 3, 6),
    'HWJSN-H': H('HiSilicon', 'Kirin710', 'Mali-G51', '1080x2340', 3, 4),
    'HWBLN-H': H('HiSilicon', 'Kirin655', 'Mali-T830', '1080x1920', 3, 3),
    'hwH60': H('HiSilicon', 'Kirin920', 'Mali-T628', '1080x1920', 3, 3),
    'hwp7': H('HiSilicon', 'Kirin910T', 'Mali-450 MP', '1080x1920', 3, 2, 4),
    'HWY560-L': H('QTI', 'MSM8909', 'Adreno (TM) 304', '480x854', 1.5, 1, 4),
    # OnePlus
    'OP5D0DL1': H('QTI', 'SM8750', 'Adreno (TM) 830', '1440x3168', 3.5, 16),
    'OnePlus7TPro': H('QTI', 'SM8150', 'Adreno (TM) 640', '1440x3120', 3.5, 8),
    'OnePlus7T': H('QTI', 'SM8150', 'Adreno (TM) 640', '1080x2400', 2.625, 8),
    'OnePlusN10': H('QTI', 'SM6350', 'Adreno (TM) 619', '1080x2400', 2.625, 6),
    'OnePlusN10METRO': H('QTI', 'SM6350', 'Adreno (TM) 619', '1080x2400', 2.625, 6),
    'OnePlusNordCE': H('QTI', 'SM7225', 'Adreno (TM) 619', '1080x2400', 2.625, 8),
    'OnePlusN100METRO': H('QTI', 'SM4250', 'Adreno (TM) 610', '720x1600', 2, 4),
    'OnePlus7Pro': H('QTI', 'SM8150', 'Adreno (TM) 640', '1440x3120', 3.5, 8),
    'OnePlus7ProTMO': H('QTI', 'SM8150', 'Adreno (TM) 640', '1440x3120', 3.5, 8),
    'OnePlus7': H('QTI', 'SM8150', 'Adreno (TM) 640', '1080x2340', 2.625, 6),
    # Motorola
    'miami': H('QTI', 'SM6375', 'Adreno (TM) 619', '1080x2400', 2.625, 8),
    'aion': H('Mediatek', 'MT6877V', 'Mali-G68 MC4', '1080x2400', 2.625, 8),
    'devonn': H('QTI', 'SM4375', 'Adreno (TM) 619', '1080x2400', 2.625, 4),
    'tonga': H('Mediatek', 'MT6765', 'PowerVR Rogue GE8320', '720x1600', 2, 4),
    'odessa': H('QTI', 'SM7125', 'Adreno (TM) 618', '1080x2340', 2.625, 4),
    'sofiap_sprout': H('QTI', 'SM6150', 'Adreno (TM) 612', '1080x2300', 2.625, 4),
    'racer': H('QTI', 'SM7250', 'Adreno (TM) 620', '1080x2340', 2.625, 6),
    'troika_sprout': H('Samsung', 'exynos9609', 'Mali-G72', '1080x2520', 2.625, 4),
    'astro': H('QTI', 'SM6125', 'Adreno (TM) 610', '1080x2340', 2.625, 4),
    'rav': H('QTI', 'SM6125', 'Adreno (TM) 610', '720x1600', 2, 4),
}

def era(rel_major, brand):
    b = brand.lower()
    if b in ('huawei', 'honor'):
        if rel_major >= 8: return H('HiSilicon', 'Kirin710', 'Mali-G51', '1080x2340', 2.75, 4)
        if rel_major >= 6: return H('Mediatek', 'MT6735', 'Mali-T720', '720x1280', 2, 2, 4)
        return H('Mediatek', 'MT6582', 'Mali-400 MP', '480x854', 1.5, 1, 4)
    if rel_major >= 12: return H('QTI', 'SM6375', 'Adreno (TM) 619', '1080x2400', 2.625, 6)
    if rel_major >= 9: return H('QTI', 'SM6125', 'Adreno (TM) 610', '1080x2340', 2.625, 4)
    if rel_major >= 7: return H('Mediatek', 'MT6762', 'PowerVR Rogue GE8320', '720x1440', 2, 3)
    if rel_major >= 6: return H('Mediatek', 'MT6735', 'Mali-T720', '720x1280', 2, 2, 4)
    return H('QTI', 'MSM8226', 'Adreno (TM) 305', '720x1280', 2, 1, 4)

def main():
    d = json.load(open(P, encoding='utf-8'))
    known = fallback = 0
    for b in d['brands']:
        for m in b['models']:
            hw = KNOWN.get(m['device'])
            if hw: known += 1
            else:
                fallback += 1
                try: rel = int(str(m.get('release') or m['fingerprint'].split(':')[1].split('/')[0]).split('.')[0])
                except Exception: rel = 9
                hw = era(rel, m['brand'])
            m.update(hw)
    json.dump(d, open(P, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
    print('known', known, 'fallback', fallback)

if __name__ == '__main__':
    main()
