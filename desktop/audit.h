#pragma once
#include "backend.h"
#include "model.h"
#include <QElapsedTimer>
#include <memory>

// GoF Decorator: a cross-cutting concern is applied without changing controllers.
class AuditedBackend final:public IBackend {
    std::unique_ptr<IBackend> inner;
public:
    explicit AuditedBackend(std::unique_ptr<IBackend> transport):inner(std::move(transport)){
        if(!inner)throw std::invalid_argument("Transporte requerido");
        connect(inner.get(),&IBackend::failed,this,&IBackend::failed);
        connect(inner.get(),&IBackend::busyChanged,this,&IBackend::busyChanged);
        connect(inner.get(),&IBackend::requestFinished,this,&IBackend::requestFinished);
    }
    void request(QString path,QJsonObject body={},QByteArray method="GET",Callback callback={}) override {
        auto elapsed=std::make_shared<QElapsedTimer>();elapsed->start();
        inner->request(path,std::move(body),method,[this,path,elapsed,callback=std::move(callback)](QJsonValue value){
            emit observed(path,elapsed->elapsed());
            if(callback)callback(value);
        });
    }
    void image(QString path,std::function<void(QByteArray)> callback) override {inner->image(std::move(path),std::move(callback));}
};
inline std::unique_ptr<IBackend> createBackend(){
    return std::make_unique<AuditedBackend>(std::make_unique<BackendModel>());
}
