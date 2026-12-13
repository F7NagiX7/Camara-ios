# Convierte realesr-general-x4v3.pth (Real-ESRGAN) a ONNX
import sys, torch, torch.nn as nn, torch.nn.functional as F
class Net(nn.Module):
    def __init__(s):
        super().__init__()
        b=[nn.Conv2d(3,64,3,1,1), nn.PReLU(64)]
        for _ in range(32): b+=[nn.Conv2d(64,64,3,1,1), nn.PReLU(64)]
        b.append(nn.Conv2d(64,48,3,1,1)); s.body=nn.ModuleList(b)
    def forward(s,x):
        y=x
        for l in s.body: y=l(y)
        return F.pixel_shuffle(y,4)+F.interpolate(x,scale_factor=4,mode='nearest')
m=Net(); sd=torch.load(sys.argv[1],map_location='cpu',weights_only=True)
m.load_state_dict(sd.get('params',sd)); m.eval()
torch.onnx.export(m,torch.zeros(1,3,112,112),sys.argv[2],input_names=['in'],output_names=['out'],opset_version=17,dynamo=False)
