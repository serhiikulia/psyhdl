grammar Psy;
file: component+ 'experiment' ID ('for' root=ID)? '{' change* 'run' duration 'step' duration ';' '}' EOF;
component: 'module' ID '{' (decl | instance)+ ('continuous' '{' equation+ '}')? connection* trigger* handler* '}';
instance: type=ID name=ID ';';
path: ID ('.' ID)*;
connection: source=path arrow=('->'|'-|') target=path ('weight' (value | parameter=path))? ';';
trigger: ('when' path 'crosses' direction=('above'|'below') value | 'after' duration)
         '{' 'emit' eventName=ID ';' '}';
handler: 'on' path '{' action+ '}';
action: path '+=' expr ';';
decl: (kind=('state'|'parameter') ID '=' value | kind='input' 'signal' ID) ';';
value: '-'? NUM;
equation: 'd' '(' ID ')' '/' 'dt' '=' expr ';';
expr: '-' expr
    | '(' expr ')'
    | NUM
    | path
    | expr op=('*'|'/') expr
    | expr op=('+'|'-') expr;
change: 'at' duration path '=' value ';';
duration: NUM unit=('s'|'ms');
ID: [a-zA-Z_][a-zA-Z_0-9]*;
NUM: [0-9]+ ('.' [0-9]+)?;
COMMENT: '//' ~[\r\n]* -> skip;
WS: [ \t\r\n]+ -> skip;
