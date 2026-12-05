#pragma once
#include <QtWidgets>

namespace haslo {
inline QString richChatText(const QString& source){
    QString safe,remaining=source;
    const QRegularExpression inlineCode("`[^`\\n]*`");int position=0;
    auto matches=inlineCode.globalMatch(source);
    const auto plain=[](QString value){return value.replace("<u>","HASLOUNDERLINEOPEN9A").replace("</u>","HASLOUNDERLINECLOSE9A");};
    while(matches.hasNext()){const auto match=matches.next();safe+=plain(source.mid(position,match.capturedStart()-position));safe+=match.captured();position=match.capturedEnd();}
    safe+=plain(source.mid(position));
    safe.remove(QRegularExpression("!\\[[^\\]]*\\]\\([^)]*\\)"));
    QTextDocument document;document.setDefaultFont(QFont("Segoe UI",11));document.setMarkdown(safe,QTextDocument::MarkdownNoHTML);
    return document.toHtml().replace("HASLOUNDERLINEOPEN9A","<u>").replace("HASLOUNDERLINECLOSE9A","</u>");
}
inline void addChatContent(QVBoxLayout* layout,const QString& source,QObject* receiver,std::function<void(QString)> openLink){
    const auto prose=[&](const QString& text){if(text.trimmed().isEmpty())return;auto* label=new QLabel(richChatText(text));label->setObjectName("messageBody");label->setWordWrap(true);label->setTextInteractionFlags(Qt::TextSelectableByMouse|Qt::LinksAccessibleByMouse);label->setOpenExternalLinks(false);QObject::connect(label,&QLabel::linkActivated,receiver,openLink);layout->addWidget(label);};
    QRegularExpression fences("^```([^\\n]*)\\n(.*?)^```[ \\t]*$",QRegularExpression::MultilineOption|QRegularExpression::DotMatchesEverythingOption);
    int position=0;auto matches=fences.globalMatch(source);
    while(matches.hasNext()){
        const auto match=matches.next();prose(source.mid(position,match.capturedStart()-position));position=match.capturedEnd();
        const auto code=match.captured(2);auto* frame=new QFrame;frame->setObjectName("codeBlock");auto* box=new QVBoxLayout(frame);box->setContentsMargins(12,8,12,12);auto* header=new QHBoxLayout;auto* language=new QLabel(match.captured(1).trimmed().isEmpty()?"Código":match.captured(1).trimmed());language->setTextFormat(Qt::PlainText);language->setObjectName("caption");header->addWidget(language,1);auto* copy=new QPushButton("Copiar");copy->setObjectName("cardAction");QObject::connect(copy,&QPushButton::clicked,receiver,[code]{QApplication::clipboard()->setText(code);});header->addWidget(copy);box->addLayout(header);
        auto* scroll=new QScrollArea;scroll->setWidgetResizable(false);auto* label=new QLabel(code);label->setObjectName("codeText");label->setTextFormat(Qt::PlainText);label->setTextInteractionFlags(Qt::TextSelectableByMouse);label->setFont(QFont("Consolas",11));label->adjustSize();scroll->setWidget(label);scroll->setMinimumHeight(qMin(300,qMax(48,label->sizeHint().height()+24)));scroll->setMaximumHeight(320);box->addWidget(scroll);layout->addWidget(frame);
    }
    prose(source.mid(position));
}
}
