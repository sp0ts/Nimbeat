import multiprocessing,time,sys
def f():
    while True: pass
ps=[multiprocessing.Process(target=f,daemon=True) for _ in range(int(sys.argv[1]))]
[p.start() for p in ps]; time.sleep(float(sys.argv[2]))
